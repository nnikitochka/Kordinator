package su.nnedition.kord.dao

import org.junit.jupiter.api.Test
import su.nnedition.kord.dao.bookmark.MediaBookmarkDao
import su.nnedition.kord.domain.bookmark.BookmarkKind
import su.nnedition.kord.repository.bookmark.MediaBookmarkRepository
import java.sql.Timestamp
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaBookmarkRepositoryContractTest {
    @Test
    fun updatesPositionWithoutOverwritingCreationTimeAcrossAccountsAndKinds() = LeafAccountRepositoryFixture().use { fixture ->
        val bookmarks: MediaBookmarkRepository = MediaBookmarkDao(fixture.source)
        val owner = fixture.owner
        val reader = fixture.reader
        val track = BookmarkKind.TRACK
        val video = BookmarkKind.VIDEO
        bookmarks.save(owner, track, 7, 1000, "first")
        bookmarks.save(owner, video, 7, 4000, "video")
        bookmarks.save(reader, track, 7, 9000, "reader")
        bookmarks.save(owner, track, 5, 5000, null)
        bookmarks.save(owner, track, 9, 9000, null)

        val old = Instant.parse("2000-01-01T00:00:00Z")
        fixture.source.connection.use { connection ->
            connection.prepareStatement("UPDATE track_bookmark SET created_at = ?, updated_at = ? WHERE user_id = ?").use { statement ->
                statement.setTimestamp(1, Timestamp.from(old))
                statement.setTimestamp(2, Timestamp.from(old))
                statement.setLong(3, owner)
                assertEquals(3, statement.executeUpdate())
            }
        }
        assertEquals(listOf(5L, 7L, 9L), bookmarks.list(owner, track).map { it.mediaId })
        val before = bookmarks.list(owner, track).single { it.mediaId == 7L }
        bookmarks.save(owner, track, 7, 1500, null)
        val after = bookmarks.list(owner, track).first()
        assertEquals(7L, after.mediaId)
        assertEquals(1500L, after.positionMillis)
        assertNull(after.comment)
        assertEquals(before.createdAt, after.createdAt)
        assertTrue(after.updatedAt.isAfter(old))
        assertEquals(4000L, bookmarks.list(owner, video).single().positionMillis)
        assertEquals(9000L, bookmarks.list(reader, track).single().positionMillis)

        assertTrue(bookmarks.delete(owner, track, 7))
        assertFalse(bookmarks.delete(owner, track, 7))
        assertEquals(listOf(5L, 9L), bookmarks.list(owner, track).map { it.mediaId })
        assertEquals(7L, bookmarks.list(owner, video).single().mediaId)
        assertEquals(7L, bookmarks.list(reader, track).single().mediaId)
        assertTrue(bookmarks.list(reader, video).isEmpty())
    }
}
