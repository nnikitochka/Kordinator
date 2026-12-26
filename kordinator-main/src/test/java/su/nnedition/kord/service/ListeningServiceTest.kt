package su.nnedition.kord.service

import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.security.LocalAuthService
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito
import su.nnedition.kord.dao.listening.ListeningDao
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.domain.catalog.CatalogTrack
import su.nnedition.kord.service.listening.ListeningConflict
import su.nnedition.kord.domain.listening.ListeningIntervalEvent
import su.nnedition.kord.service.listening.ListeningService
import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ListeningServiceTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun aggregatesUniqueAndRepeatedCoverageAndAcknowledgesRetries() {
        withFixture { service, userId ->
            val sessionId = UUID.randomUUID()
            assertTrue(service.openSession(userId, sessionId, TRACK_ID, null))

            val first = interval(UUID.randomUUID(), sessionId, 0, 8_000)
            val second = interval(UUID.randomUUID(), sessionId, 0, 8_000)
            assertEquals(listOf(first.eventId), service.record(userId, listOf(first), null))
            assertEquals(listOf(second.eventId), service.record(userId, listOf(second), null))
            assertEquals(listOf(first.eventId), service.record(userId, listOf(first), null))

            val history = service.history(userId, null, 10).single()
            assertEquals(2, history.completedListens)
            assertEquals(8_000, history.uniqueCoveredMs)
            assertEquals(16_000, history.totalCoveredMs)
            assertEquals(2, history.intervals.size)
        }
    }

    @Test
    fun countsOnlyDistinctCoverageTowardEachEightyPercentListen() {
        withFixture { service, userId ->
            val sessionId = UUID.randomUUID()
            service.openSession(userId, sessionId, TRACK_ID, null)
            val first = interval(UUID.randomUUID(), sessionId, 0, 7_999)
            service.record(userId, listOf(first), null)
            assertEquals(0, service.history(userId, null, 10).single().completedListens)

            val overlapping = interval(UUID.randomUUID(), sessionId, 7_000, 8_500)
            service.record(userId, listOf(overlapping), null)
            val history = service.history(userId, null, 10).single()
            assertEquals(1, history.completedListens)
            assertEquals(8_500, history.uniqueCoveredMs)
            assertEquals(9_499, history.totalCoveredMs)
        }
    }

    @Test
    fun rejectsConflictingEventIdsAndDoesNotPersistPartOfBatch() {
        withFixture { service, userId ->
            val sessionId = UUID.randomUUID()
            service.openSession(userId, sessionId, TRACK_ID, null)
            val eventId = UUID.randomUUID()
            val original = interval(eventId, sessionId, 0, 8_000)
            service.record(userId, listOf(original), null)

            assertFailsWith<ListeningConflict> {
                service.record(userId, listOf(original.copy(endMs = 8_001)), null)
            }
            assertEquals(1, service.history(userId, null, 10).single().intervals.size)
        }
    }

    @Test
    fun appliesLibraryScopeBeforeCreatingSessionsOrIntervals() {
        withFixture { service, userId ->
            assertNull(service.record(userId, listOf(interval(UUID.randomUUID(), UUID.randomUUID(), 0, 8_000)), emptySet()))
            assertTrue(service.history(userId, null, 10).isEmpty())
            assertTrue(service.history(userId, emptySet(), 10).isEmpty())
        }
    }

    private fun withFixture(block: (ListeningService, Long) -> Unit) {
        val config = HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:listening_${UUID.randomUUID()};hsqldb.tx=mvcc"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        }
        HikariDataSource(config).use { dataSource ->
            KordinatorDatabase.migrate(dataSource)
            val userId = LocalAuthService(LocalAuthDao(dataSource))
                .createInitialAdmin("admin", "a strong password for tests")
            val catalog = Mockito.mock(KtorCoreMediaCatalogService::class.java)
            Mockito.`when`(catalog.track(TRACK_ID, null)).thenReturn(
                CatalogTrack(TRACK_ID, LIBRARY_ID, "track.flac", "Track", null, null, null, null, null, null, null, 10, 0, Instant.EPOCH),
            )
            Mockito.`when`(catalog.track(TRACK_ID, emptySet())).thenReturn(null)
            block(ListeningService(ListeningDao(dataSource), catalog), userId)
        }
    }

    private fun interval(eventId: UUID, sessionId: UUID, startMs: Long, endMs: Long) =
        ListeningIntervalEvent(eventId, sessionId, TRACK_ID, startMs, endMs)

    private companion object {
        const val TRACK_ID = 7L
        const val LIBRARY_ID = 1L
    }
}
