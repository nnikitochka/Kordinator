package su.nnedition.kord.service

import chameleon.playlist.SpecificPlaylist
import su.nnedition.kord.domain.Playlist
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.playlist.PlaylistImportHandler
import org.apache.commons.lang3.tuple.Pair
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference

class PlaylistServiceAutoImportTest {
    @TempDir
    lateinit var playlistFolder: Path

    @Test
    fun autoImportPassesSourceFileToPlaylistHandlerAndPersistsThroughKordinatorStorage() {
        val storage = mock(PlaylistRuntimeStorage::class.java)
        val security = mock(SecurityService::class.java)
        val settings = mock(SettingsService::class.java)
        val watcher = mock(PathWatcherService::class.java)
        val mediaFiles = mock(MediaFileService::class.java)
        val importedLocation = AtomicReference<Path>()
        val handler = object : PlaylistImportHandler(mediaFiles, settings) {
            override fun canHandle(playlistClass: Class<out SpecificPlaylist>) = true
            override fun handle(inputSpecificPlaylist: SpecificPlaylist, location: Path): Pair<List<su.nnedition.kord.domain.MediaFile>, List<String?>> {
                importedLocation.set(location)
                return Pair.of(emptyList(), emptyList())
            }
        }
        val file = playlistFolder.resolve("favorites.m3u")
        Files.writeString(file, "#EXTM3U\n")
        `when`(settings.getPlaylistFolder()).thenReturn(playlistFolder.toString())
        `when`(storage.adminId()).thenReturn(7L)
        `when`(storage.importedId("favorites.m3u")).thenReturn(null)
        `when`(storage.createImported(org.mockito.ArgumentMatchers.eq(7L), org.mockito.ArgumentMatchers.eq("favorites"), org.mockito.ArgumentMatchers.eq("favorites.m3u"), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyList())).thenReturn(23)
        `when`(storage.get(23)).thenReturn(Playlist().apply { id = 23; name = "favorites"; shared = true })
        val service = PlaylistService(storage, security, settings, emptyList(), listOf(handler), watcher)

        service.importPlaylists()

        assertEquals(file, importedLocation.get())
        verify(storage).createImported(org.mockito.ArgumentMatchers.eq(7L), org.mockito.ArgumentMatchers.eq("favorites"), org.mockito.ArgumentMatchers.eq("favorites.m3u"), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyList())
    }
}
