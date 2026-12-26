package su.nnedition.kord.audit

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.slf4j.LoggerFactory
import su.nnedition.kord.repository.audit.JournalArchiveRepository
import su.nnedition.kord.repository.audit.JournalRepository

/** Публикует архивы за полные месяцы по UTC и координирует чтение журнала с публикацией архивов. */
class EventJournalArchiveService(
    private val journal: JournalRepository,
    private val archiveFiles: JournalArchiveRepository,
    home: Path,
    private val clock: Clock = Clock.systemUTC(),
) : AuditEventStore, AutoCloseable {
    private val registry = journal.archives
    private val reader = EventJournalReader(journal, archiveFiles)
    private val running = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "event-journal-archive").apply { isDaemon = true }
    }
    private val defaultPath = home.resolve("event-archives").toAbsolutePath().normalize().toString()
    private val defaults = StoredArchiveSettings(defaultPath, 90)

    init {
        if (registry.settings() == null) registry.saveSettings(defaultPath, defaults.hotDays)
        executor.scheduleWithFixedDelay({ runCatching { runNow() } }, 1, 24, TimeUnit.HOURS)
    }

    override fun record(event: AuditEvent) = journal.record(event)

    override fun list(filter: AuditEventFilter): AuditEventPage = reader.list(filter)

    fun settings(): EventJournalArchiveSettings {
        val settings = registry.settings() ?: defaults
        return EventJournalArchiveSettings(
            settings.path, settings.hotDays, defaultPath, settings.lastRunAt?.toString(),
            settings.lastRunResult, settings.lastRunMessage, running.get(),
        )
    }

    fun updateSettings(
        archivePath: String,
        hotDays: Int,
        actorId: String? = null,
        actorName: String? = null,
    ): EventJournalArchiveSettings {
        require(hotDays in 1..3650)
        val path = archiveDirectory(archivePath.trim().ifEmpty { defaultPath }).toString()
        val previous = registry.saveSettings(path, hotDays) ?: defaults
        if (previous.path != path || previous.hotDays != hotDays) {
            record(
                AuditEvent(
                    category = "system", action = "event_journal_archive_settings_updated",
                    initiatorType = if (actorId == null) InitiatorType.AUTOMATIC else InitiatorType.USER,
                    initiatorId = actorId, initiatorName = actorName, result = AuditResult.SUCCESS,
                    summary = "Event journal archive settings updated",
                    details = mapOf(
                        "beforePath" to previous.path, "beforeHotDays" to previous.hotDays.toString(),
                        "afterPath" to path, "afterHotDays" to hotDays.toString(),
                    ),
                    occurredAt = clock.instant(),
                ),
            )
        }
        return settings()
    }

    private fun archiveDirectory(value: String): Path {
        val path = Path.of(value).toAbsolutePath().normalize()
        require(path.isAbsolute && path.fileName != null)
        Files.createDirectories(path)
        require(Files.isDirectory(path) && Files.isWritable(path))
        return path
    }

    fun <T> withArchiveSnapshot(block: (List<EventJournalArchiveEntry>) -> T): T = journal.snapshot {
        val entries = registry.entries()
        check(entries.all { Files.isRegularFile(Path.of(it.path)) }) { "A registered event journal archive is missing" }
        block(entries)
    }

    fun trigger(actorId: String, actorName: String) {
        if (running.compareAndSet(false, true)) executor.execute { runArchive(actorId, actorName) }
    }

    fun runNow(actorId: String? = null, actorName: String? = null) {
        if (running.compareAndSet(false, true)) runArchive(actorId, actorName)
    }

    private fun runArchive(actorId: String?, actorName: String?) {
        try {
            val result = try {
                journal.publish { exportCompleteMonths() }
                AuditResult.SUCCESS
            } catch (failure: Exception) {
                logger.warn("Event journal archive failed", failure)
                AuditResult.FAILURE
            }
            val message = if (result == AuditResult.SUCCESS) "Archive run completed"
                else "Archive run failed; source events were retained where publication did not complete"
            runCatching { registry.saveRun(clock.instant(), result.name, message) }
                .onFailure { logger.warn("Could not save event journal archive status", it) }
            record(
                AuditEvent(
                    category = "system", action = "event_journal_archive",
                    initiatorType = if (actorId == null) InitiatorType.AUTOMATIC else InitiatorType.USER,
                    initiatorId = actorId, initiatorName = actorName, result = result,
                    summary = "Event journal archive run $result", occurredAt = clock.instant(),
                ),
            )
        } finally {
            running.set(false)
        }
    }

    private fun exportCompleteMonths() {
        val config = settings()
        val root = archiveDirectory(config.archivePath)
        val cutoff = clock.instant().minus(config.hotDays.toLong(), ChronoUnit.DAYS)
        val first = registry.earliestBefore(cutoff) ?: return
        val published = registry.entries().mapTo(mutableSetOf()) { it.from to it.to }
        var month = YearMonth.from(first.atZone(ZoneOffset.UTC))
        while (month.plusMonths(1).startUtc() <= cutoff) {
            val from = month.startUtc()
            val end = month.plusMonths(1).startUtc()
            if ((from to end) !in published) {
                val entry = EventJournalArchiveEntry(root.resolve("events-$month.sqlite").toString(), from, end)
                exportMonth(entry)
            }
            month = month.plusMonths(1)
        }
    }

    private fun YearMonth.startUtc() = atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant()

    private fun exportMonth(entry: EventJournalArchiveEntry) {
        val rows = registry.events(entry.from, entry.to)
        if (rows.isEmpty()) return
        val target = Path.of(entry.path)
        val staged = Files.createTempFile(target.parent, ".${target.fileName}-", ".staging")
        try {
            archiveFiles.write(staged, rows)
            archiveFiles.verify(staged, rows)
            if (Files.exists(target)) {
                archiveFiles.verify(target, rows)
            } else {
                Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE)
            }
            registry.register(entry, rows)
        } finally {
            Files.deleteIfExists(staged)
        }
    }

    override fun close() {
        executor.shutdownNow()
    }

    private companion object {
        val logger = LoggerFactory.getLogger(EventJournalArchiveService::class.java)
    }
}
