package su.nnedition.kord.dao

import java.sql.SQLException
import java.util.UUID
import org.hsqldb.jdbc.JDBCDataSource
import su.nnedition.kord.dao.lyrics.LyricsMetadataDao
import su.nnedition.kord.domain.lyrics.LyricsFileSignature
import su.nnedition.kord.repository.lyrics.LyricsMetadataRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KordinatorLyricsMetadataRepositoryTest {
    @Test
    fun lyricsRepositoryReplacesSignatureSnapshotAtomically() {
        val source = JDBCDataSource().apply {
            setUrl("jdbc:hsqldb:mem:lyrics_repository_${UUID.randomUUID()};hsqldb.tx=mvcc;sql.enforce_size=false")
            setUser("sa")
        }
        try {
            // Минимальная схема синтетического теста с теми же полями и внешним ключом, что у track_lyrics.
            source.connection.use { connection ->
                connection.createStatement().use {
                    it.execute("CREATE TABLE media_file (id INT PRIMARY KEY)")
                    it.execute("CREATE TABLE track_lyrics (media_file_id INT PRIMARY KEY REFERENCES media_file(id) ON DELETE CASCADE, " +
                        "sidecar_modified BIGINT NOT NULL, sidecar_size BIGINT NOT NULL)")
                    it.execute("INSERT INTO media_file (id) VALUES (1), (2), (3)")
                }
            }
            val metadata: LyricsMetadataRepository = LyricsMetadataDao(source)
            val first = LyricsFileSignature(100, 10)
            val second = LyricsFileSignature(200, 20)
            val changed = LyricsFileSignature(201, 21)
            assertFalse(metadata.hasLyrics(1))
            metadata.replaceAll(mapOf(1 to first, 2 to second))
            assertTrue(metadata.hasLyrics(1))
            assertTrue(metadata.hasLyrics(2))
            assertFalse(metadata.hasLyrics(3))
            metadata.replaceAll(mapOf(2 to changed, 3 to first))
            val expected = mapOf(2 to changed, 3 to first)
            fun stored(): Map<Int, LyricsFileSignature> = source.connection.use { connection ->
                connection.createStatement().use { statement ->
                    statement.executeQuery("SELECT media_file_id, sidecar_modified, sidecar_size FROM track_lyrics").use { rows ->
                        buildMap {
                            while (rows.next()) put(rows.getInt(1), LyricsFileSignature(rows.getLong(2), rows.getLong(3)))
                        }
                    }
                }
            }
            assertFalse(metadata.hasLyrics(1))
            assertEquals(expected, stored())
            assertFailsWith<SQLException> { metadata.replaceAll(linkedMapOf(1 to first, 999 to changed)) }
            assertEquals(expected, stored())
            metadata.replaceAll(emptyMap())
            assertFalse(metadata.hasLyrics(2))
            assertFalse(metadata.hasLyrics(3))
        } finally {
            source.connection.use { it.createStatement().use { statement -> statement.execute("SHUTDOWN") } }
        }
    }
}
