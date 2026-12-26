package su.nnedition.kord.dao

import java.sql.SQLException
import java.util.UUID
import org.hsqldb.jdbc.JDBCDataSource
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.dao.playback.SavedPlayQueueDao
import su.nnedition.kord.domain.playback.SavedPlayQueue
import su.nnedition.kord.repository.playback.SavedPlayQueueRepository
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

class KordinatorSavedPlayQueueRepositoryTest {
    @Test
    fun queueRepositoryPreservesDuplicatesAccountIsolationAndRollsBackFailedReplacement() {
        val source = JDBCDataSource().apply {
            setUrl("jdbc:hsqldb:mem:queue_repository_${UUID.randomUUID()};hsqldb.tx=mvcc;sql.enforce_size=false")
            setUser("sa")
        }
        try {
            KordinatorDatabase.migrate(source)
            val auth = LocalAuthService(LocalAuthDao(source))
            val owner = auth.createInitialAdmin("owner", "test account password")
            val reader = auth.createUser("reader", "test account password")
            val queues: SavedPlayQueueRepository = SavedPlayQueueDao(source)
            val empty = SavedPlayQueue(emptyList(), null, 0, null)
            assertEquals(empty, queues.get(owner))
            queues.save(owner, listOf(7, 7, 9), 7, 500)
            queues.save(reader, listOf(11), null, 0)
            queues.save(owner, listOf(9, 7, 9), 9, 900)
            val saved = queues.get(owner)
            assertEquals(listOf(9L, 7L, 9L), saved.trackIds)
            assertEquals(9L, saved.currentTrackId)
            assertEquals(900L, saved.positionMillis)
            assertNotNull(saved.updatedAt)
            val other = queues.get(reader)
            assertEquals(listOf(11L), other.trackIds)
            assertEquals(null, other.currentTrackId)

            // Искусственное ограничение тестовой базы вызывает ошибку после изменения заголовка и удаления прежних треков.
            source.connection.use { connection ->
                connection.createStatement().use {
                    it.execute("ALTER TABLE user_play_queue_track ADD CONSTRAINT ck_test_queue_track CHECK (track_id <> 999)")
                }
            }
            assertFailsWith<SQLException> { queues.save(owner, listOf(9, 999), 9, 300) }
            assertEquals(saved, queues.get(owner))
            assertEquals(other, queues.get(reader))
            queues.clear(owner)
            assertEquals(empty, queues.get(owner))
            assertEquals(other, queues.get(reader))
            queues.clear(reader)
            assertEquals(empty, queues.get(reader))
        } finally {
            source.connection.use { it.createStatement().use { statement -> statement.execute("SHUTDOWN") } }
        }
    }
}
