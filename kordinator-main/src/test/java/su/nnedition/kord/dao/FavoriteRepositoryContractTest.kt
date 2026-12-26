package su.nnedition.kord.dao

import org.junit.jupiter.api.Test
import su.nnedition.kord.dao.user.FavoriteDao
import su.nnedition.kord.domain.user.FavoriteEntry
import su.nnedition.kord.domain.user.FavoriteTarget
import su.nnedition.kord.repository.user.FavoriteRepository
import java.sql.Timestamp
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FavoriteRepositoryContractTest {
    @Test
    fun keepsOrderIdempotenceAndSeparateAccountLibraryAndMediaKinds() = LeafAccountRepositoryFixture().use { fixture ->
        val favorites: FavoriteRepository = FavoriteDao(fixture.source)
        val owner = fixture.owner
        val reader = fixture.reader
        listOf(20L, 10L, 30L).forEach { assertTrue(favorites.setTrack(owner, it, true)) }
        assertTrue(favorites.setTrack(reader, 10, true))

        // Фиксированные даты проверяют сортировку без ожидания часов системы.
        fixture.source.connection.use { connection ->
            connection.prepareStatement("UPDATE favorite_track SET created_at = ? WHERE user_id = ? AND track_id = ?").use { statement ->
                for ((trackId, day) in listOf(10L to 1, 20L to 1, 30L to 2)) {
                    statement.setTimestamp(1, Timestamp.from(Instant.parse("2000-01-0${day}T00:00:00Z")))
                    statement.setLong(2, owner)
                    statement.setLong(3, trackId)
                    assertEquals(1, statement.executeUpdate())
                }
            }
        }
        assertTrue(favorites.setTrack(owner, 10, true))
        assertEquals(listOf(30L, 10L, 20L), favorites.trackIds(owner, ordered = true))
        assertEquals(setOf(10L, 20L, 30L), favorites.trackIds(owner, ordered = false).toSet())
        assertTrue(favorites.setTrack(owner, 10, false))
        assertEquals(listOf(30L, 20L), favorites.trackIds(owner, ordered = true))
        assertEquals(listOf(10L), favorites.trackIds(reader, ordered = true))

        repeat(2) { assertTrue(favorites.setEntry(owner, 1, "Shared name", true, FavoriteTarget.ALBUM)) }
        assertTrue(favorites.setEntry(owner, 2, "Shared name", true, FavoriteTarget.ALBUM))
        assertTrue(favorites.setEntry(owner, 1, "Shared name", true, FavoriteTarget.ARTIST))
        assertTrue(favorites.setEntry(reader, 1, "Shared name", true, FavoriteTarget.ALBUM))
        val firstEntry = FavoriteEntry(1, "Shared name")
        val secondEntry = FavoriteEntry(2, "Shared name")
        val albums = favorites.entries(owner, FavoriteTarget.ALBUM)
        assertEquals(2, albums.size)
        assertEquals(setOf(firstEntry, secondEntry), albums.toSet())
        assertEquals(listOf(firstEntry), favorites.entries(owner, FavoriteTarget.ARTIST))
        assertTrue(favorites.setEntry(owner, 1, "Shared name", false, FavoriteTarget.ALBUM))
        assertEquals(listOf(secondEntry), favorites.entries(owner, FavoriteTarget.ALBUM))
        assertEquals(listOf(firstEntry), favorites.entries(owner, FavoriteTarget.ARTIST))
        assertEquals(listOf(firstEntry), favorites.entries(reader, FavoriteTarget.ALBUM))
    }
}
