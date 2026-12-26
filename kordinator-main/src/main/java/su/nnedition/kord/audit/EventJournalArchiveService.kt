package su.nnedition.kord.audit

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import su.nnedition.kord.serialization.KordinatorJson
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.sql.Connection
import su.nnedition.kord.dao.audit.TransactionalAuditRecorder
import java.sql.Timestamp
import java.time.Instant
import java.time.Clock
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantReadWriteLock
import javax.sql.DataSource
import kotlin.concurrent.read
import kotlin.concurrent.write

/** Durable archive registry and reader. All journal reads share a lock with export/publication. */
class EventJournalArchiveService(
    private val dataSource: DataSource,
    private val hotStore: JdbcAuditEventStore,
    private val home: Path,
    private val clock: Clock = Clock.systemUTC(),
) : AuditEventStore, TransactionalAuditRecorder, AutoCloseable {
    private val lock = ReentrantReadWriteLock(true)
    private val running = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "event-journal-archive").apply { isDaemon = true } }
    private val defaultPath = home.resolve("event-archives").toAbsolutePath().normalize()
    init {
        ensureDefaultSettings()
        executor.scheduleWithFixedDelay({ runCatching { archive(null, null) } }, 1, 24, TimeUnit.HOURS)
    }

    override fun record(event: AuditEvent) = lock.read { hotStore.record(event) }
    override fun record(connection: Connection, event: AuditEvent) = lock.read { hotStore.record(connection, event) }

    fun settings(): EventJournalArchiveSettings = dataSource.connection.use { c ->
        c.prepareStatement("select archive_path, hot_days, last_run_at, last_run_result, last_run_message from event_journal_archive_settings where id = 1").use { s ->
            s.executeQuery().use { rs ->
                if (!rs.next()) EventJournalArchiveSettings(defaultPath.toString(), 90, defaultPath.toString(), null, null, null, running.get())
                else EventJournalArchiveSettings(rs.getString(1), rs.getInt(2), defaultPath.toString(), rs.getTimestamp(3)?.toInstant()?.toString(), rs.getString(4), rs.getString(5), running.get())
            }
        }
    }

    fun updateSettings(archivePath: String, hotDays: Int, actorId: String? = null, actorName: String? = null): EventJournalArchiveSettings {
        require(hotDays in 1..3650)
        val path = if (archivePath.isBlank()) defaultPath else Path.of(archivePath.trim()).toAbsolutePath().normalize()
        require(path.isAbsolute && path.fileName != null)
        Files.createDirectories(path)
        require(Files.isDirectory(path) && Files.isWritable(path))
        var oldPath = defaultPath.toString()
        var oldHotDays = 90
        dataSource.connection.use { c ->
            c.prepareStatement("select archive_path, hot_days from event_journal_archive_settings where id = 1").use { s ->
                s.executeQuery().use { rs -> if (rs.next()) { oldPath = rs.getString(1); oldHotDays = rs.getInt(2) } }
            }
            c.prepareStatement("update event_journal_archive_settings set archive_path = ?, hot_days = ? where id = 1").use { s ->
                s.setString(1, path.toString()); s.setInt(2, hotDays)
                if (s.executeUpdate() == 0) c.prepareStatement("insert into event_journal_archive_settings (id, archive_path, hot_days) values (1, ?, ?)").use { i -> i.setString(1, path.toString()); i.setInt(2, hotDays); i.executeUpdate() }
            }
        }
        if (oldPath != path.toString() || oldHotDays != hotDays) hotStore.record(AuditEvent(
            category = "system", action = "event_journal_archive_settings_updated",
            initiatorType = if (actorId == null) InitiatorType.AUTOMATIC else InitiatorType.USER,
            initiatorId = actorId, initiatorName = actorName, result = AuditResult.SUCCESS,
            summary = "Event journal archive settings updated",
            details = mapOf("beforePath" to oldPath, "beforeHotDays" to oldHotDays.toString(), "afterPath" to path.toString(), "afterHotDays" to hotDays.toString()),
            occurredAt = clock.instant(),
        ))
        return settings()
    }

    fun trigger(actorId: String, actorName: String) {
        if (running.compareAndSet(false, true)) executor.execute { runArchive(actorId, actorName) }
    }

    fun <T> withArchiveSnapshot(block: (List<EventJournalArchiveEntry>) -> T): T = lock.read {
        val entries = registry()
        check(entries.all { Files.isRegularFile(Path.of(it.path)) }) { "A registered event journal archive is missing" }
        block(entries)
    }

    fun runNow(actorId: String? = null, actorName: String? = null) {
        if (!running.compareAndSet(false, true)) return
        runArchive(actorId, actorName)
    }

    private fun archive(actorId: String?, actorName: String?) {
        if (running.compareAndSet(false, true)) runArchive(actorId, actorName)
    }

    private fun runArchive(actorId: String?, actorName: String?) {
        var result = "SUCCESS"
        var message = "Archive run completed"
        try {
            lock.write {
                val config = settings()
                val root = Path.of(config.archivePath).toAbsolutePath().normalize()
                Files.createDirectories(root)
                require(Files.isDirectory(root) && Files.isWritable(root))
                val cutoff = clock.instant().minusSeconds(config.hotDays.toLong() * 86400)
                val first = dataSource.connection.use { c -> c.prepareStatement("select min(occurred_at) from event_journal where occurred_at < ?").use { s -> s.setTimestamp(1, Timestamp.from(cutoff)); s.executeQuery().use { rs -> if (rs.next()) rs.getTimestamp(1)?.toInstant() else null } } }
                if (first != null) {
                    var month = YearMonth.from(first.atZone(ZoneOffset.UTC).toLocalDate())
                    val last = YearMonth.from(cutoff.atZone(ZoneOffset.UTC).toLocalDate())
                    while (month <= last && month.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant() <= cutoff) {
                        exportMonth(root, month)
                        month = month.plusMonths(1)
                    }
                }
            }
        } catch (_: Exception) {
            result = "FAILURE"
            message = "Archive run failed; source events were retained where publication did not complete"
        } finally {
            runCatching {
                dataSource.connection.use { c ->
                    c.prepareStatement("update event_journal_archive_settings set last_run_at = ?, last_run_result = ?, last_run_message = ? where id = 1").use { s ->
                        s.setTimestamp(1, Timestamp.from(clock.instant())); s.setString(2, result); s.setString(3, message.take(240)); s.executeUpdate()
                    }
                }
            }
            hotStore.record(AuditEvent(
                category = "system", action = "event_journal_archive", initiatorType = if (actorId == null) InitiatorType.AUTOMATIC else InitiatorType.USER,
                initiatorId = actorId, initiatorName = actorName, result = if (result == "SUCCESS") AuditResult.SUCCESS else AuditResult.FAILURE,
                summary = "Event journal archive run $result",
                occurredAt = clock.instant(),
            ))
            running.set(false)
        }
    }

    private fun exportMonth(root: Path, month: YearMonth) {
        val from = month.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant()
        val to = month.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant()
        val existing = registry().firstOrNull { it.from == from && it.to == to }
        if (existing != null) return
        val target = root.resolve("events-${month}.sqlite")
        val staged = root.resolve(".events-${month}-${System.nanoTime()}.staging")
        val rows = dataSource.connection.use { c -> c.prepareStatement("select * from event_journal where occurred_at >= ? and occurred_at < ? order by id").use { s -> s.setTimestamp(1, Timestamp.from(from)); s.setTimestamp(2, Timestamp.from(to)); s.executeQuery().use { rs -> buildList { while (rs.next()) add(readRecord(rs)) } } } }
        if (rows.isEmpty()) return
        try {
            Class.forName("org.sqlite.JDBC")
            java.sql.DriverManager.getConnection("jdbc:sqlite:${staged}").use { c ->
                c.createStatement().use { it.execute("create table event_journal (id integer primary key, occurred_at text not null, category text not null, action text not null, initiator_type text not null, initiator_id text, initiator_name text, target_type text, target_id text, target_name text, result text not null, summary text, details_json text not null, operation_id text)"); it.execute("create index event_journal_time_id on event_journal (occurred_at desc, id desc)"); it.execute("create index event_journal_category_time on event_journal (category, occurred_at desc)") }
                c.prepareStatement("insert into event_journal values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)").use { s ->
                    rows.forEach { r ->
                        val e = r.event
                        val values = arrayOf<Any?>(r.id, fixedInstant(e.occurredAt), e.category, e.action, e.initiatorType.name, e.initiatorId, e.initiatorName, e.targetType, e.targetId, e.targetName, e.result.name, e.summary, KordinatorJson.storage.encodeToString(e.details), e.operationId)
                        values.forEachIndexed { i, v -> s.setObject(i + 1, v) }; s.addBatch()
                    }
                    s.executeBatch()
                }
            }
            java.sql.DriverManager.getConnection("jdbc:sqlite:${staged}").use { c ->
                verifyArchive(c, rows)
            }
            if (Files.exists(target)) {
                java.sql.DriverManager.getConnection("jdbc:sqlite:${target.toUri()}?mode=ro").use { c -> verifyArchive(c, rows) }
                Files.delete(staged)
            } else Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE)
            dataSource.connection.use { c ->
                c.autoCommit = false
                try {
                    c.prepareStatement("insert into event_journal_archive_registry (archive_path, from_at, to_at, row_count) values (?, ?, ?, ?)").use { s -> s.setString(1, target.toString()); s.setTimestamp(2, Timestamp.from(from)); s.setTimestamp(3, Timestamp.from(to)); s.setInt(4, rows.size); s.executeUpdate() }
                    rows.chunked(500).forEach { batch ->
                        val marks = batch.joinToString(",") { "?" }
                        c.prepareStatement("delete from event_journal where id in ($marks)").use { s -> batch.forEachIndexed { index, row -> s.setLong(index + 1, row.id) }; check(s.executeUpdate() == batch.size) }
                    }
                    c.commit()
                } catch (e: Exception) { c.rollback(); throw e }
            }
        } finally { Files.deleteIfExists(staged) }
    }

    private fun verifyArchive(connection: Connection, expected: List<AuditEventRecord>) {
        connection.createStatement().use { statement ->
            statement.executeQuery("select * from event_journal order by id").use { rs ->
                expected.forEach { record -> check(rs.next() && readRecord(rs) == record) }
                check(!rs.next())
            }
        }
    }

    override fun list(filter: AuditEventFilter): AuditEventPage = lock.read {
        val limit = filter.limit.coerceIn(1, 200)
        val archives = registry()
        val unavailable = mutableListOf<UnavailableArchiveRange>()
        val candidates = mutableListOf<AuditEventRecord>()
        archives.forEach { a ->
            if (filter.from?.let { it >= a.to } == true || filter.to?.let { it < a.from } == true) return@forEach
            try {
                Class.forName("org.sqlite.JDBC")
                java.sql.DriverManager.getConnection("jdbc:sqlite:${Path.of(a.path).toUri()}?mode=ro").use { c -> retainTop(candidates, query(c, filter, limit + 1, true), limit + 1) }
            } catch (_: Exception) { unavailable += UnavailableArchiveRange(a.from.toString(), a.to.toString()) }
        }
        dataSource.connection.use { c -> retainTop(candidates, query(c, filter, limit + 1, false), limit + 1) }
        val ordered = candidates.distinctBy { it.id }.sortedWith(compareByDescending<AuditEventRecord> { it.event.occurredAt }.thenByDescending { it.id })
        val page = ordered.take(limit)
        val hasMore = ordered.size > limit
        AuditEventPage(page, if (hasMore) page.lastOrNull()?.let { AuditCursor(it.event.occurredAt, it.id).encode() } else null, unavailable)
    }

    private fun retainTop(target: MutableList<AuditEventRecord>, rows: List<AuditEventRecord>, limit: Int) {
        target.addAll(rows)
        if (target.size > limit * 2) {
            val top = target.distinctBy { it.id }.sortedWith(compareByDescending<AuditEventRecord> { it.event.occurredAt }.thenByDescending { it.id }).take(limit)
            target.clear()
            target.addAll(top)
        }
    }

    private fun query(c: Connection, f: AuditEventFilter, maxRows: Int, archive: Boolean): List<AuditEventRecord> {
        val clauses = mutableListOf<String>(); val args = mutableListOf<Any?>()
        f.from?.let { clauses += "occurred_at >= ?"; args += if (archive) fixedInstant(it) else Timestamp.from(it) }
        f.to?.let { clauses += "occurred_at <= ?"; args += if (archive) fixedInstant(it) else Timestamp.from(it) }
        f.category?.let { clauses += "category = ?"; args += it }
        f.initiatorType?.let { clauses += "initiator_type = ?"; args += it.name }
        f.initiator?.takeIf(String::isNotBlank)?.let { clauses += "(lower(coalesce(initiator_id,'')) like ? escape '!' or lower(coalesce(initiator_name,'')) like ? escape '!')"; val v = "%${escapeLike(it.lowercase())}%"; args += v; args += v }
        f.target?.takeIf(String::isNotBlank)?.let { clauses += "(lower(coalesce(target_id,'')) like ? escape '!' or lower(coalesce(target_name,'')) like ? escape '!')"; val v = "%${escapeLike(it.lowercase())}%"; args += v; args += v }
        f.result?.let { clauses += "result = ?"; args += it.name }
        f.before?.let { clauses += "(occurred_at < ? or (occurred_at = ? and id < ?))"; args += if (archive) fixedInstant(it.occurredAt) else Timestamp.from(it.occurredAt); args += if (archive) fixedInstant(it.occurredAt) else Timestamp.from(it.occurredAt); args += it.id }
        val where = if (clauses.isEmpty()) "" else " where " + clauses.joinToString(" and ")
        return c.prepareStatement("select * from event_journal$where order by occurred_at desc, id desc limit ?").use { s ->
            args.forEachIndexed { i, v -> s.setObject(i + 1, v) }; s.setInt(args.size + 1, maxRows)
            s.executeQuery().use { rs -> buildList { while (rs.next()) add(readRecord(rs)) } }
        }
    }

    private fun readRecord(rs: java.sql.ResultSet): AuditEventRecord {
        val raw = rs.getObject("occurred_at")
        val at = when (raw) { is Timestamp -> raw.toInstant(); else -> Instant.parse(raw.toString()) }
        val details = rs.getString("details_json")?.let { runCatching { KordinatorJson.storage.decodeFromString<Map<String, String>>(it) }.getOrNull() }.orEmpty()
        return AuditEventRecord(rs.getLong("id"), AuditEvent(rs.getString("category"), rs.getString("action"), InitiatorType.valueOf(rs.getString("initiator_type")), rs.getString("initiator_id"), rs.getString("initiator_name"), rs.getString("target_type"), rs.getString("target_id"), rs.getString("target_name"), AuditResult.valueOf(rs.getString("result")), rs.getString("summary"), details, rs.getString("operation_id"), at))
    }

    private fun registry(): List<EventJournalArchiveEntry> = dataSource.connection.use { c -> c.createStatement().use { s -> s.executeQuery("select archive_path, from_at, to_at from event_journal_archive_registry order by from_at").use { rs -> buildList { while (rs.next()) add(EventJournalArchiveEntry(rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getTimestamp(3).toInstant())) } } } }
    private fun ensureDefaultSettings() {
        dataSource.connection.use { c ->
            val exists = c.createStatement().use { s -> s.executeQuery("select id from event_journal_archive_settings where id = 1").use { it.next() } }
            if (!exists) c.prepareStatement("insert into event_journal_archive_settings (id, archive_path, hot_days) values (1, ?, 90)").use { s -> s.setString(1, defaultPath.toString()); s.executeUpdate() }
        }
    }
    private fun fixedInstant(instant: Instant): String = java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSSSSSSS'Z'").withZone(ZoneOffset.UTC).format(instant)
    private fun escapeLike(value: String): String = value.replace("!", "!!").replace("%", "!%").replace("_", "!_")
    override fun close() { executor.shutdownNow() }
}
