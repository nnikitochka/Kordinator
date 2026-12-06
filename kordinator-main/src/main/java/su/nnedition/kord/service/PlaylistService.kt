package su.nnedition.kord.service

import chameleon.playlist.SpecificPlaylistFactory
import chameleon.playlist.SpecificPlaylistProvider
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.Playlist
import su.nnedition.kord.service.playlist.PlaylistExportHandler
import su.nnedition.kord.util.StringUtil
import org.slf4j.LoggerFactory
import java.io.OutputStream

/** Provides playlist operations and file format conversion. */
class PlaylistService(
    private val playlistStorage: PlaylistRuntimeStorage,
    private val securityService: SecurityService,
    private val settingsService: SettingsService,
    exportHandlers: List<PlaylistExportHandler>,
) {
    private val exportHandlers = exportHandlers.sortedBy { it.order }

    val allPlaylists: List<Playlist> get() = playlistStorage.all()

    fun getPublicPlaylist(id: Int): Playlist? = playlistStorage.getPublic(id)

    fun getReadablePlaylistsForUser(username: String): List<Playlist> =
        playlistStorage.readable(username)

    fun getWritablePlaylistsForUser(username: String): List<Playlist> {
        if (securityService.isAdmin(username)) return getReadablePlaylistsForUser(username)
        return playlistStorage.writable(username)
    }

    fun getPlaylist(id: Int): Playlist? = playlistStorage.get(id)

    fun getPlaylistUsers(playlistId: Int): List<String> = playlistStorage.readers(playlistId)

    fun getFilesInPlaylist(id: Int): List<MediaFile> = getFilesInPlaylist(id, false)

    fun getFilesInPlaylist(id: Int, includeNotPresent: Boolean): List<MediaFile> =
        playlistStorage.files(id, includeNotPresent)

    fun setFilesInPlaylist(id: Int, files: List<MediaFile>) {
        playlistStorage.replaceTracks(id, files)
    }

    fun refreshPlaylistsStats() {
        // Track counts and durations are derived from the ordered track rows at read time.
    }

    fun refreshPlaylistStats(id: Int) {
        // Track counts and durations are derived from the ordered track rows at read time.
    }

    fun createPlaylist(playlist: Playlist) {
        playlistStorage.create(playlist)
    }

    fun addPlaylistUser(playlist: Playlist, username: String) {
        playlistStorage.addReader(playlist.id, username)
    }

    fun deletePlaylistUser(playlist: Playlist, username: String) {
        playlistStorage.removeReader(playlist.id, username)
    }

    fun isReadAllowed(playlist: Playlist, username: String?): Boolean {
        if (username == null) return false
        if (username == playlist.username || playlist.shared) return true
        return getPlaylistUsers(playlist.id).contains(username)
    }

    fun isWriteAllowed(playlist: Playlist, username: String?): Boolean = username != null && username == playlist.username

    fun deletePlaylist(id: Int) {
        playlistStorage.delete(id)
    }

    fun updatePlaylist(playlist: Playlist) {
        // Runtime stats are projections and are not persisted separately.
    }

    fun getExportPlaylistExtension(): String {
        val format = settingsService.getPlaylistExportFormat()
        val provider = SpecificPlaylistFactory.getInstance().findProviderById(format)
        return provider.contentTypes[0].extensions[0]
    }

    @Throws(Exception::class)
    fun exportPlaylist(id: Int, out: OutputStream) {
        val format = settingsService.getPlaylistExportFormat()
        val provider = SpecificPlaylistFactory.getInstance().findProviderById(format)
        val specificPlaylist = exportHandler(provider).handle(id, provider)
        specificPlaylist.writeTo(out, StringUtil.ENCODING_UTF8)
    }

    private fun exportHandler(provider: SpecificPlaylistProvider): PlaylistExportHandler = exportHandlers
        .firstOrNull { it.canHandle(provider.javaClass) }
        ?: throw RuntimeException("No export handler for ${provider.javaClass.name}")

    companion object {
        private val log = LoggerFactory.getLogger(PlaylistService::class.java)

        @JvmStatic
        fun notNull(value: Any?, message: String) {
            if (value == null) throw IllegalArgumentException(message)
        }
    }
}
