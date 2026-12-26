package su.nnedition.kord.audit

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.dao.audit.AuditEventDao
import su.nnedition.kord.dao.audit.SqliteJournalArchive
import su.nnedition.kord.runtime.KordinatorDatabase
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.Clock
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EventJournalArchiveServiceTest {
    @TempDir lateinit var temp: Path

    @Test
    fun archivesCompleteUtcMonthsAndReadsOldPathAfterSettingChanges() {
        val dataSource = database()
        dataSource.use {
            KordinatorDatabase.migrate(it)
            val hot = AuditEventDao(it)
            val oldPath = temp.resolve("archive-one")
            val service = EventJournalArchiveService(hot, SqliteJournalArchive, temp, testClock())
            service.use {
                service.updateSettings(oldPath.toString(), 1)
                val month = YearMonth.now(ZoneOffset.UTC).minusMonths(1)
                val inside = month.atEndOfMonth().atTime(23, 59, 59).toInstant(ZoneOffset.UTC)
                val boundary = month.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant()
                hot.record(event("inside", inside))
                hot.record(event("boundary", boundary))

                service.runNow("admin")

                assertTrue(Files.isRegularFile(oldPath.resolve("events-$month.sqlite")))
                assertEquals(listOf("boundary", "inside"), service.list(AuditEventFilter(category = "test", limit = 20)).events.map { it.event.action })
                val firstPage = service.list(AuditEventFilter(category = "test", limit = 1))
                assertEquals("boundary", firstPage.events.single().event.action)
                assertEquals("inside", service.list(AuditEventFilter(category = "test", before = AuditCursor.decode(firstPage.nextCursor), limit = 1)).events.single().event.action)
                assertEquals("SUCCESS", service.settings().lastRunResult)
                service.updateSettings(temp.resolve("archive-two").toString(), 1)
                assertEquals(listOf("boundary", "inside"), service.list(AuditEventFilter(category = "test", limit = 20)).events.map { it.event.action })
                Files.delete(oldPath.resolve("events-$month.sqlite"))
                assertEquals(1, service.list(AuditEventFilter(category = "test", limit = 20)).unavailableArchives.size)
            }
        }
    }

    @Test
    fun failedVerificationKeepsHotRowsAndReportsFailure() {
        val dataSource = database()
        dataSource.use {
            KordinatorDatabase.migrate(it)
            val hot = AuditEventDao(it)
            val archivePath = temp.resolve("broken-archive")
            Files.createDirectories(archivePath)
            val month = YearMonth.now(ZoneOffset.UTC).minusMonths(2)
            Files.writeString(archivePath.resolve("events-$month.sqlite"), "not a sqlite database")
            hot.record(event("retained", month.atDay(10).atStartOfDay(ZoneOffset.UTC).toInstant()))
            val service = EventJournalArchiveService(hot, SqliteJournalArchive, temp, testClock())
            service.use {
                service.updateSettings(archivePath.toString(), 1)
                service.runNow("admin")
                assertEquals("FAILURE", service.settings().lastRunResult)
                assertTrue(service.settings().lastRunMessage!!.contains("retained"))
                assertEquals(listOf("retained"), hot.list(AuditEventFilter(category = "test", limit = 20)).events.map { it.event.action })
                assertFalse(service.withArchiveSnapshot { it.isNotEmpty() })
            }
        }
    }

    @Test
    fun filtersAndCursorMatchAcrossLiveAndArchivedEvents() {
        database().use { source ->
            KordinatorDatabase.migrate(source)
            val journal = AuditEventDao(source)
            val clock = testClock()
            val old = YearMonth.now(clock).minusMonths(1).atDay(5).atStartOfDay(ZoneOffset.UTC).toInstant()
            val recent = clock.instant()
            val original = event("first", old).copy(
                initiatorName = "Ow_ner!",
                targetId = "release%42",
                details = mapOf("title" to "Album", "api-key" to "omitted", "password" to "omitted"),
            )
            journal.record(original)
            journal.record(original.copy(action = "second"))
            journal.record(original.copy(action = "recent", occurredAt = recent))
            journal.record(original.copy(action = "wrong target", targetId = "releaseX42"))
            journal.record(original.copy(action = "wrong actor", initiatorName = "owXner!"))
            journal.record(original.copy(action = "wrong result", result = AuditResult.FAILURE))
            val filter = AuditEventFilter(
                from = old, to = recent, category = "test", initiatorType = InitiatorType.AUTOMATIC,
                initiator = "OW_NER!", target = "RELEASE%42", result = AuditResult.SUCCESS, limit = 1,
            )
            val before = journal.list(filter.copy(limit = 10))
            assertEquals(listOf("recent", "second", "first"), before.events.map { it.event.action })
            EventJournalArchiveService(journal, SqliteJournalArchive, temp, clock).use { service ->
                service.updateSettings("", 1)
                service.runNow()
                assertEquals(1, service.withArchiveSnapshot { it.size })
                assertEquals(before, service.list(filter.copy(limit = 10)))
                val first = service.list(filter)
                val second = service.list(filter.copy(before = AuditCursor.decode(first.nextCursor)))
                val third = service.list(filter.copy(before = AuditCursor.decode(second.nextCursor)))
                assertEquals(before.events, first.events + second.events + third.events)
                assertNull(third.nextCursor)
                assertEquals(
                    mapOf("title" to "Album", "_truncated_or_redacted" to "true"),
                    third.events.single().event.details,
                )
            }
        }
    }

    @Test
    fun failedRegistryUpdateRollsBackDeletesAndAllowsRetry() {
        database().use { source ->
            KordinatorDatabase.migrate(source)
            val journal = AuditEventDao(source)
            val clock = testClock()
            val month = YearMonth.now(clock).minusMonths(1)
            val from = month.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant()
            val end = month.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant()
            journal.record(event("one", from))
            journal.record(event("two", from))
            val rows = journal.archives.events(from, end)
            assertEquals(2, rows.size)
            val entry = EventJournalArchiveEntry(temp.resolve("events-$month.sqlite").toString(), from, end)
            val missing = rows.last().copy(id = -1)
            assertFailsWith<IllegalStateException> {
                journal.archives.register(entry, rows + missing)
            }
            assertTrue(journal.archives.entries().isEmpty())
            assertEquals(rows, journal.archives.events(from, end))

            // Публикация на диске завершилась, но транзакция её регистрации не была зафиксирована.
            SqliteJournalArchive.write(Path.of(entry.path), rows)
            EventJournalArchiveService(journal, SqliteJournalArchive, temp, clock).use { service ->
                service.updateSettings(temp.toString(), 1)
                service.runNow()
                service.runNow()
                assertEquals(listOf(entry), service.withArchiveSnapshot { it })
                assertTrue(journal.archives.events(from, end).isEmpty())
                assertEquals(rows.reversed(), service.list(AuditEventFilter(category = "test")).events)
            }
        }
    }

    @Test
    fun transactionalEventsUseCallerCommitAndRollback() {
        database().use { source ->
            KordinatorDatabase.migrate(source)
            val journal = AuditEventDao(source)
            source.connection.use { connection ->
                connection.autoCommit = false
                journal.record(connection, event("rolled back", testClock().instant()))
                connection.rollback()
                journal.record(connection, event("committed", testClock().instant()))
                connection.commit()
            }
            assertEquals(listOf("committed"), journal.list(AuditEventFilter()).events.map { it.event.action })
        }
    }

    private fun database(): HikariDataSource = HikariDataSource(HikariConfig().apply {
        jdbcUrl = "jdbc:hsqldb:mem:event_archive_${UUID.randomUUID()};shutdown=true"
        driverClassName = "org.hsqldb.jdbc.JDBCDriver"
        username = "sa"
        password = ""
        maximumPoolSize = 3
    })

    private fun event(action: String, at: Instant) = AuditEvent(
        category = "test", action = action, initiatorType = InitiatorType.AUTOMATIC,
        result = AuditResult.SUCCESS, details = mapOf("purpose" to "archive-test"), occurredAt = at,
    )

    private fun testClock(): Clock {
        val now = YearMonth.now(ZoneOffset.UTC).atDay(15).atTime(12, 0).toInstant(ZoneOffset.UTC)
        return Clock.fixed(now, ZoneOffset.UTC)
    }
}
