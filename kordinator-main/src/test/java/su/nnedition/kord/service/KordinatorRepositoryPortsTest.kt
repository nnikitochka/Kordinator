package su.nnedition.kord.service

import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import su.nnedition.kord.domain.catalog.CatalogAlbum
import su.nnedition.kord.domain.catalog.CatalogTrack
import su.nnedition.kord.repository.user.TrackNoteRepository
import su.nnedition.kord.repository.user.UserRatingRepository
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KordinatorRepositoryPortsTest {
    private val catalog = mock(MediaCatalogService::class.java)
    private val libraryId = 12L
    private val trackId = 7L
    private val userId = 1L
    private val access = setOf(libraryId)
    private val track = CatalogTrack(trackId, libraryId, "song.flac", "Song", null, null, null, null, null, null, null, 180, 0, null)
    private val album = CatalogAlbum(libraryId, "Album", null, null, null, 1, 180)

    @Test
    fun noteServiceValidatesAccessBeforeWritingThroughThePort() {
        val notes = mock(TrackNoteRepository::class.java)
        val service = TrackNoteService(notes, catalog)

        assertFailsWith<IllegalArgumentException> { service.set(userId, trackId, " ", access) }
        assertFailsWith<IllegalArgumentException> { service.set(userId, trackId, "x".repeat(4097), access) }
        assertFalse(service.set(userId, trackId, "blocked", emptySet()))
        assertFalse(service.delete(userId, trackId, emptySet()))
        verifyNoInteractions(notes)

        doReturn(track).`when`(catalog).track(trackId, access)
        doReturn(true).`when`(notes).save(userId, trackId, "private")
        doReturn(true).`when`(notes).delete(userId, trackId)
        assertTrue(service.set(userId, trackId, "  private  ", access))
        assertTrue(service.delete(userId, trackId, access))
        verify(notes).save(userId, trackId, "private")
        verify(notes).delete(userId, trackId)
    }

    @Test
    fun ratingServiceRejectsForbiddenWritesAndClearsRatingsThroughThePort() {
        val ratings = mock(UserRatingRepository::class.java)
        val service = UserRatingService(ratings, catalog)

        assertFailsWith<IllegalArgumentException> { service.set(userId, trackId, 6, access) }
        assertFailsWith<IllegalArgumentException> { service.setAlbum(userId, -1, album.name, 5, access) }
        assertFailsWith<IllegalArgumentException> { service.setAlbum(userId, libraryId, " ", 5, access) }
        assertFalse(service.set(userId, trackId, 4, emptySet()))
        assertFalse(service.setAlbum(userId, libraryId, album.name, 4, emptySet()))
        verifyNoInteractions(ratings)

        doReturn(track).`when`(catalog).track(trackId, access)
        doReturn(album).`when`(catalog).album(libraryId, album.name, access)
        doReturn(true).`when`(ratings).save(userId, trackId, 4)
        doReturn(true).`when`(ratings).save(userId, trackId, null)
        doReturn(true).`when`(ratings).saveAlbum(userId, libraryId, album.name, 5)
        doReturn(true).`when`(ratings).saveAlbum(userId, libraryId, album.name, null)
        assertTrue(service.set(userId, trackId, 4, access))
        assertTrue(service.set(userId, trackId, 0, access))
        assertTrue(service.setAlbum(userId, libraryId, album.name, 5, access))
        assertTrue(service.setAlbum(userId, libraryId, album.name, 0, access))
        verify(ratings).save(userId, trackId, 4)
        verify(ratings).save(userId, trackId, null)
        verify(ratings).saveAlbum(userId, libraryId, album.name, 5)
        verify(ratings).saveAlbum(userId, libraryId, album.name, null)
    }
}
