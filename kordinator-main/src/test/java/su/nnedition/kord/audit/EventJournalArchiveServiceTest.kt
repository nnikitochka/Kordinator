package su.nnedition.kord.audit

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.dao.JdbcHelper
import su.nnedition.kord.runtime.KordinatorDatabase
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.Clock
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EventJournalArchiveServiceTest {
    @TempDir lateinit var temp: Path

    @Test
    fun archivesCompleteUtcMonthsAndReadsOldPathAfterSettingChanges() {
        val dataSource = database()
        dataSource.use {
            KordinatorDatabase.migrate(it)
            val hot = JdbcAuditEventStore(JdbcHelper(it))
            val oldPath = temp.resolve("archive-one")
            val service = EventJournalArchiveService(it, hot, temp, testClock())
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
                assertEquals("inside", service.list(AuditEventFilter(category = "test", before = JdbcAuditEventStore.decodeCursor(firstPage.nextCursor), limit = 1)).events.single().event.action)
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
            val hot = JdbcAuditEventStore(JdbcHelper(it))
            val archivePath = temp.resolve("broken-archive")
            Files.createDirectories(archivePath)
            val month = YearMonth.now(ZoneOffset.UTC).minusMonths(2)
            Files.writeString(archivePath.resolve("events-$month.sqlite"), "not a sqlite database")
            hot.record(event("retained", month.atDay(10).atStartOfDay(ZoneOffset.UTC).toInstant()))
            val service = EventJournalArchiveService(it, hot, temp, testClock())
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
