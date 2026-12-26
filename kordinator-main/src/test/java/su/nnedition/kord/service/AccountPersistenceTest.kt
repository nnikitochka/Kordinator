package su.nnedition.kord.service

import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.hsqldb.jdbc.JDBCDataSource
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.dao.bookmark.MediaBookmarkDao
import su.nnedition.kord.dao.library.LibraryScanDao
import su.nnedition.kord.dao.listening.ListeningDao
import su.nnedition.kord.dao.playback.SavedPlayQueueDao
import su.nnedition.kord.dao.playlist.UserPlaylistDao
import su.nnedition.kord.dao.settings.LocalUserSettingsStore
import su.nnedition.kord.dao.settings.ScrobblingSettingsDao
import su.nnedition.kord.domain.user.StoredScrobblingSettings
import su.nnedition.kord.dao.sharing.CatalogShareDao
import su.nnedition.kord.dao.user.FavoriteDao
import su.nnedition.kord.dao.user.TrackNoteDao
import su.nnedition.kord.dao.user.UserRatingDao
import su.nnedition.kord.domain.catalog.CatalogTrack
import su.nnedition.kord.domain.listening.ListeningIntervalEvent
import su.nnedition.kord.domain.user.TransferKind
import su.nnedition.kord.repository.listening.ListeningRepository
import su.nnedition.kord.repository.playlist.UserPlaylistRepository
import su.nnedition.kord.repository.user.TrackNoteRepository
import su.nnedition.kord.repository.user.UserRatingRepository
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.listening.ListeningConflict
import su.nnedition.kord.service.listening.ListeningService

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AccountPersistenceTest {
    private val source = JDBCDataSource().apply {
        setUrl("jdbc:hsqldb:mem:account_" + UUID.randomUUID() + ";hsqldb.tx=mvcc;sql.enforce_size=false")
        setUser("sa")
    }
    private val catalog = mock(MediaCatalogService::class.java)
    private val auth = LocalAuthService(LocalAuthDao(source))
    private val track = CatalogTrack(7, 1, "song.flac", "Song", null, null, null, null, null, null, null, 180, 0, null)
    private var owner = 0L
    private var reader = 0L

    @BeforeAll
    fun setup() {
        KordinatorDatabase.migrate(source)
        owner = auth.createInitialAdmin("owner", "test account password")
        reader = auth.createUser("reader", "test account password")
        doReturn(track).`when`(catalog).track(track.id, null)
        doReturn(listOf(track)).`when`(catalog).tracksByCoreIds(listOf(track.id), null)
        doReturn(listOf(track, track)).`when`(catalog).tracksByCoreIds(listOf(track.id, track.id), null)
    }

    @AfterAll
    fun shutdown() {
        source.connection.use { it.createStatement().use { statement -> statement.execute("SHUTDOWN") } }
    }

    @Test
    fun accountRepositoryScopesExpireWhenTheirCallbackReturns() {
        val playlists: UserPlaylistRepository = UserPlaylistDao(source)
        val escapedRead = playlists.read { this }
        val escapedWrite = playlists.write { this }
        val sessions: ListeningRepository = ListeningDao(source)
        val escapedListeningWrite = sessions.write { this }
        assertFailsWith<IllegalStateException> { escapedRead.trackIds(-1) }
        assertFailsWith<IllegalStateException> { escapedWrite.owns(owner, -1) }
        assertFailsWith<IllegalStateException> { escapedListeningWrite.lockSession(owner, UUID.randomUUID()) }
    }

    @Test
    fun playlistPreservesDuplicatesAndRollsBackWhenTheFinalLookupFails() {
        val playlists = UserPlaylistService(UserPlaylistDao(source), catalog)
        val ids = listOf(track.id, track.id)
        val id = playlists.create(owner, "Original", ids).id
        assertNull(playlists.get(reader, id))
        assertEquals(listOf(reader), playlists.setReaders(owner, id, listOf(reader)))
        assertEquals(2, playlists.list(reader).single().trackCount)
        assertEquals(0, playlists.list(reader, emptySet()).single().trackCount)
        assertNull(playlists.update(reader, id, "Denied", emptyList()))
        val failingCatalog = mock(MediaCatalogService::class.java)
        doReturn(listOf(track)).doThrow(IllegalStateException("catalog unavailable"))
            .`when`(failingCatalog).tracksByCoreIds(listOf(track.id), null)
        assertFailsWith<IllegalStateException> {
            UserPlaylistService(UserPlaylistDao(source), failingCatalog).update(owner, id, "Changed", listOf(track.id))
        }
        assertEquals("Original", playlists.getForRuntime(id)?.name)
        assertEquals(ids, playlists.runtimeTrackIds(id))
        assertTrue(playlists.delete(owner, id))
    }

    @Test
    fun conflictingIntervalRollsBackEarlierEventsInTheSameBatch() {
        val listening = ListeningService(ListeningDao(source), catalog)
        val first = ListeningIntervalEvent(UUID.randomUUID(), UUID.randomUUID(), track.id, 0, 144_000)
        val next = first.copy(eventId = UUID.randomUUID())
        listening.record(owner, listOf(first), null)
        assertFailsWith<ListeningConflict> {
            listening.record(owner, listOf(next, first.copy(endMs = 145_000)), null)
        }
        assertEquals(listOf(first.eventId), listening.history(owner, null, 5).single().intervals.map { it.eventId })
        assertEquals(mapOf(track.id to 1L), listening.popularTrackCounts(listOf(track.id), 10))
    }

    @Test
    fun bookmarksAndNotesRespectAccessAndEndOfTrackPolicy() {
        val bookmarks = TrackBookmarkService(MediaBookmarkDao(source), catalog)
        assertTrue(bookmarks.set(owner, track.id, 1000, null))
        assertEquals(1000L, bookmarks.list(owner).single().positionMillis)
        assertFalse(bookmarks.set(owner, track.id, 170_000, null, emptySet()))
        assertTrue(bookmarks.set(owner, track.id, 170_000, null))
        assertTrue(bookmarks.list(owner).isEmpty())
        val notes = TrackNoteService(TrackNoteDao(source), catalog)
        notes.set(owner, track.id, "  private  ")
        assertNull(notes.get(reader, track.id))
        assertFalse(notes.delete(owner, track.id, emptySet()))
        assertEquals("private", notes.get(owner, track.id)?.note)
    }

    @Test
    fun jdbcRepositoryPortsPreserveUpdatesDeletesAndAccountIsolation() {
        val notes: TrackNoteRepository = TrackNoteDao(source)
        val ratings: UserRatingRepository = UserRatingDao(source)
        val trackId = track.id + 1
        val albumName = "Repository contract album"

        assertTrue(notes.save(owner, trackId, "first"))
        val createdAt = requireNotNull(notes.get(owner, trackId)).createdAt
        assertTrue(notes.save(owner, trackId, "updated"))
        assertEquals("updated", notes.get(owner, trackId)?.note)
        assertEquals(createdAt, notes.get(owner, trackId)?.createdAt)
        assertNull(notes.get(reader, trackId))
        assertTrue(notes.save(reader, trackId, "reader"))
        assertTrue(notes.delete(owner, trackId))
        assertNull(notes.get(owner, trackId))
        assertEquals("reader", notes.get(reader, trackId)?.note)
        assertTrue(notes.delete(reader, trackId))

        assertTrue(ratings.save(owner, trackId, 2))
        assertTrue(ratings.save(owner, trackId, 4))
        assertEquals(4, ratings.get(owner, trackId))
        assertNull(ratings.get(reader, trackId))
        assertTrue(ratings.save(reader, trackId, 5))
        assertTrue(ratings.save(owner, trackId, null))
        assertNull(ratings.get(owner, trackId))
        assertEquals(5, ratings.get(reader, trackId))
        assertTrue(ratings.save(reader, trackId, null))

        assertTrue(ratings.saveAlbum(owner, track.libraryId, albumName, 1))
        assertTrue(ratings.saveAlbum(owner, track.libraryId, albumName, 3))
        assertEquals(3, ratings.getAlbum(owner, track.libraryId, albumName))
        assertNull(ratings.getAlbum(reader, track.libraryId, albumName))
        assertTrue(ratings.saveAlbum(reader, track.libraryId, albumName, 5))
        assertTrue(ratings.saveAlbum(owner, track.libraryId, albumName, null))
        assertNull(ratings.getAlbum(owner, track.libraryId, albumName))
        assertEquals(5, ratings.getAlbum(reader, track.libraryId, albumName))
        assertTrue(ratings.saveAlbum(reader, track.libraryId, albumName, null))
    }

    @Test
    fun ratingsAndFavoritesCanBeCleared() {
        val ratings = UserRatingService(UserRatingDao(source), catalog)
        ratings.set(owner, track.id, 4)
        assertEquals(4, ratings.get(owner, track.id))
        ratings.set(owner, track.id, 0)
        assertNull(ratings.get(owner, track.id))
        val favorites = FavoriteService(FavoriteDao(source), catalog)
        repeat(2) { favorites.set(owner, track.id, true) }
        assertEquals(listOf(track), favorites.list(owner, 5, 0))
        assertEquals(0L, favorites.count(owner, emptySet()))
        favorites.set(owner, track.id, false)
        assertTrue(favorites.list(owner, 5, 0).isEmpty())
    }

    @Test
    fun queueAndShareKeepOrderAndOwnerBoundaries() {
        val ids = listOf(track.id, track.id)
        val queue = SavedPlayQueueService(SavedPlayQueueDao(source), catalog)
        queue.save(owner, ids, track.id, 500)
        assertEquals(ids, queue.get(owner).trackIds)
        assertTrue(queue.get(reader).trackIds.isEmpty())
        val shares = CatalogShareService(CatalogShareDao(source), catalog)
        val link = shares.create(owner, ids, " link ", null, null)
        val token = requireNotNull(link.token)
        assertNull(shares.get(reader, link.id))
        assertNull(shares.get(owner, link.id)?.token)
        assertEquals(ids, shares.publicShare(token)?.trackIds)
        assertEquals(1L, shares.get(owner, link.id)?.visitCount)
        assertTrue(shares.delete(owner, link.id))
        assertNull(shares.publicShare(token))
    }

    @Test
    fun interruptedScanIsMarkedFailed() {
        val jobs = LibraryScanDao(source)
        val id = UUID.randomUUID().toString()
        jobs.enqueue(id, 1, Instant.now())
        assertTrue(jobs.claim(id))
        assertFalse(jobs.claim(id))
        jobs.recoverInterruptedScans()
        assertEquals("FAILED", jobs.latestScan(1)?.state)
    }

    @Test
    fun preferencesAndTransferCountersRemainAccountScoped() {
        val settings = LocalUserSettingsStore(source)
        settings.modify(owner) { it.showNowPlayingEnabled = false }
        assertFalse(settings.get(owner, "owner").showNowPlayingEnabled)
        assertTrue(settings.get(reader, "reader").showNowPlayingEnabled)
        val scrobbling = ScrobblingSettingsDao(source)
        val credentials = StoredScrobblingSettings("owner", "ciphertext", true, null, null, false)
        scrobbling.save(owner, credentials)
        assertEquals(credentials, scrobbling.readRow(owner))
        assertNull(scrobbling.readRow(reader))
        assertTrue(scrobbling.hasEncryptedData())
        val updated = credentials.copy(passwordCiphertext = null, tokenCiphertext = "another ciphertext")
        scrobbling.save(owner, updated)
        assertEquals(updated, scrobbling.readRow(owner))
        scrobbling.disable(owner)
        assertFalse(scrobbling.hasEncryptedData())
        val stats = auth.transferStatistics
        repeat(2) { stats.record(owner, TransferKind.STREAM, 30) }
        assertEquals(60L, stats.all().single { it.username == "owner" }.streamed)
        assertEquals(0L, stats.all().single { it.username == "reader" }.streamed)
    }
}
