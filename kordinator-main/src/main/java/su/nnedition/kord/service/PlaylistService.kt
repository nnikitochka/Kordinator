package su.nnedition.kord.service

import chameleon.playlist.SpecificPlaylist
import chameleon.playlist.SpecificPlaylistFactory
import chameleon.playlist.SpecificPlaylistProvider
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.Playlist
import su.nnedition.kord.domain.User
import su.nnedition.kord.service.playlist.PlaylistExportHandler
import su.nnedition.kord.service.playlist.PlaylistImportHandler
import su.nnedition.kord.util.StringUtil
import org.apache.commons.io.FilenameUtils
import org.slf4j.LoggerFactory
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.WatchEvent
import java.time.Instant
import java.util.function.BiConsumer

/** Loads and persists playlists and watches their configured import directory. */
class PlaylistService(
    private val playlistStorage: PlaylistRuntimeStorage,
    private val securityService: SecurityService,
    private val settingsService: SettingsService,
    exportHandlers: List<PlaylistExportHandler>,
    importHandlers: List<PlaylistImportHandler>,
    private val pathWatcherService: PathWatcherService,
) {
    private val exportHandlers = exportHandlers.sortedBy { it.order }
    private val importHandlers = importHandlers.sortedBy { it.getOrder() }

    private val playlistModified = BiConsumer<Path, WatchEvent<Path>> { directory, event ->
        importPlaylist(directory.resolve(event.context()))
    }

    @Throws(IOException::class)
    fun init() {
        addPlaylistFolderWatcher()
    }

    fun addPlaylistFolderWatcher() {
        val playlistFolder = Paths.get(settingsService.getPlaylistFolder())
        if (Files.exists(playlistFolder) && Files.isDirectory(playlistFolder)) {
            try {
                val ignoreEvent = BiConsumer<Path, WatchEvent<Path>> { _, _ -> }
                pathWatcherService.setWatcher("Playlist folder watcher", playlistFolder, playlistModified, ignoreEvent, playlistModified, ignoreEvent)
            } catch (_: Exception) {
                log.warn("Issues setting watcher for folder: {}", playlistFolder)
            }
        }
    }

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
        if (playlistStorage.refreshImported(id, Instant.now(), files)) return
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

    private fun importHandler(playlist: SpecificPlaylist): PlaylistImportHandler = importHandlers
        .firstOrNull { it.canHandle(playlist.javaClass) }
        ?: throw RuntimeException("No import handler for ${playlist.javaClass.name}")

    private fun exportHandler(provider: SpecificPlaylistProvider): PlaylistExportHandler = exportHandlers
        .firstOrNull { it.canHandle(provider.javaClass) }
        ?: throw RuntimeException("No export handler for ${provider.javaClass.name}")

    fun importPlaylists() {
        if (playlistStorage.adminId() == null) {
            log.info("Skipping playlist import until an enabled local administrator exists.")
            return
        }
        try {
            log.info("Starting playlist import.")
            doImportPlaylists()
            log.info("Completed playlist import.")
        } catch (failure: Throwable) {
            log.warn("Failed to import playlists: {}", failure.toString(), failure)
        }
    }

    private fun doImportPlaylists() {
        val folderPath = settingsService.getPlaylistFolder() ?: return
        val playlistFolder = Paths.get(folderPath)
        if (!Files.exists(playlistFolder)) return
        try {
            Files.walk(playlistFolder).use { it.forEach(::importPlaylist) }
        } catch (failure: IOException) {
            log.warn("Error while reading directory {} when importing playlists", playlistFolder, failure)
        }
    }

    private fun importPlaylist(file: Path) {
        if (playlistStorage.adminId() == null) return
        if (Files.isRegularFile(file) && Files.isReadable(file)) {
            try {
                val fileName = file.fileName.toString()
                val existing = playlistStorage.importedId(fileName)?.let(::getPlaylist)
                importPlaylistIfUpdated(file, existing)
            } catch (failure: Exception) {
                log.warn("Failed to auto-import playlist {}", file, failure)
            }
        }
    }

    @Throws(Exception::class)
    fun importPlaylist(
        username: String,
        playlistName: String,
        fileName: String,
        file: Path,
        inputStream: InputStream,
        existingPlaylist: Playlist?
    ): Playlist {
        val inputPlaylist = SpecificPlaylistFactory.getInstance().readFrom(inputStream, "UTF-8")
            ?: throw Exception("Unsupported playlist $fileName")
        val handler = importHandler(inputPlaylist)
        log.debug("Using {} playlist import handler", handler.javaClass.simpleName)
        val (files, errors) = handler.handle(inputPlaylist, file)
        if (files.isEmpty() && errors.isNotEmpty()) throw Exception("No songs in the playlist were found.")
        errors.forEach { log.warn("File in playlist '{}' not found: {}", fileName, it) }

        val ownerId = playlistStorage.adminId() ?: throw IllegalStateException("Playlist auto-import is deferred until an enabled local administrator exists")
        val changed = runCatching { Files.getLastModifiedTime(file).toInstant() }.getOrElse { Instant.now() }
        val id = existingPlaylist?.id ?: playlistStorage.importedId(fileName)
        if (id == null) playlistStorage.createImported(ownerId, playlistName, fileName, changed, files)
        else playlistStorage.refreshImported(id, changed, files)
        val playlist = id?.let(::getPlaylist) ?: playlistStorage.importedId(fileName)?.let(::getPlaylist)
            ?: error("Imported playlist was not stored")
        return playlist
    }

    private fun importPlaylistIfUpdated(file: Path, existingPlaylist: Playlist?) {
        val fileName = file.fileName.toString()
        val lastModified = Files.getLastModifiedTime(file).toInstant()
        if (existingPlaylist != null && lastModified <= (playlistStorage.importedChanged(existingPlaylist.id) ?: existingPlaylist.changed ?: Instant.EPOCH)) return
        Files.newInputStream(file).use { input ->
            importPlaylist(User.USERNAME_ADMIN, FilenameUtils.getBaseName(fileName), fileName, file, input, existingPlaylist)
            log.info("Auto-imported playlist {}", file)
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(PlaylistService::class.java)

        @JvmStatic
        fun notNull(value: Any?, message: String) {
            if (value == null) throw IllegalArgumentException(message)
        }
    }
}
