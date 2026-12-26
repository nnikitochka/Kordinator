package su.nnedition.kord.dao

import java.time.Instant
import java.util.UUID
import org.hsqldb.jdbc.JDBCDataSource
import su.nnedition.kord.dao.library.LibraryScanDao
import su.nnedition.kord.domain.library.LibraryScan
import su.nnedition.kord.repository.library.LibraryScanRepository
import su.nnedition.kord.runtime.KordinatorDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KordinatorLibraryScanRepositoryTest {
    @Test
    fun scanRepositoryPreservesTransitionsLibraryIsolationAndRecovery() {
        val source = JDBCDataSource().apply {
            setUrl("jdbc:hsqldb:mem:scan_repository_${UUID.randomUUID()};hsqldb.tx=mvcc;sql.enforce_size=false")
            setUser("sa")
        }
        try {
            KordinatorDatabase.migrate(source)
            val jobs: LibraryScanRepository = LibraryScanDao(source)
            val first = UUID.randomUUID().toString()
            val second = UUID.randomUUID().toString()
            val third = UUID.randomUUID().toString()
            val start = Instant.parse("2026-01-01T00:00:00Z")

            assertNull(jobs.latestScan(17))
            jobs.enqueue(first, 17, start)
            assertEquals(LibraryScan(first, 17, "QUEUED", 0, 0, start, null), jobs.findScan(first))
            assertTrue(jobs.hasActiveJob(17))
            assertFalse(jobs.hasActiveJob(18))
            assertFailsWith<IllegalArgumentException> { jobs.enqueue(second, 17, start) }
            assertNull(jobs.findScan(second))
            assertTrue(jobs.claim(first))
            assertFalse(jobs.claim(first))
            jobs.updateProgress(first, 12, 2)
            assertEquals(12L, jobs.latestScan(17)?.tracksScanned)
            assertEquals(2L, jobs.latestScan(17)?.errorCount)
            jobs.finish(first, "COMPLETED", 12, 2)
            assertFalse(jobs.hasActiveJob(17))
            assertNotNull(jobs.findScan(first)?.finishedAt)

            jobs.enqueue(second, 17, Instant.now().plusSeconds(60))
            jobs.enqueue(third, 18, start)
            assertTrue(jobs.claim(third))
            jobs.updateProgress(third, 3, 1)
            assertEquals(second, jobs.latestScan(17)?.id)
            jobs.recoverInterruptedScans()
            assertEquals("COMPLETED", jobs.findScan(first)?.state)
            assertEquals("FAILED", jobs.findScan(second)?.state)
            assertEquals(1L, jobs.findScan(second)?.errorCount)
            assertEquals("FAILED", jobs.findScan(third)?.state)
            assertEquals(3L, jobs.findScan(third)?.tracksScanned)
            assertEquals(2L, jobs.findScan(third)?.errorCount)
            assertNotNull(jobs.findScan(second)?.finishedAt)
            assertNotNull(jobs.findScan(third)?.finishedAt)
            assertFalse(jobs.hasActiveJob(17))
            assertFalse(jobs.hasActiveJob(18))
        } finally {
            source.connection.use { it.createStatement().use { statement -> statement.execute("SHUTDOWN") } }
        }
    }
}
