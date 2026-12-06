package su.nnedition.kord.service

import su.nnedition.kord.dao.MediaFileDao
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.Playlist
import java.time.Instant

/** Compatibility projection for core runtime consumers; playlist rows and ordered tracks live in Kordinator storage. */
open class PlaylistRuntimeStorage(
    private val playlists: UserPlaylistService,
    private val mediaFiles: MediaFileDao,
) {
    open fun all(): List<Playlist> = playlists.publicPlaylistIdsForRuntime().mapNotNull { projectPublic(it) }

    open fun readable(username: String): List<Playlist> {
        val userId = playlists.runtimeUserId(username) ?: return all().filter { it.shared }
        return playlists.list(userId).mapNotNull { project(it.id) }
    }

    open fun writable(username: String): List<Playlist> {
        val userId = playlists.runtimeUserId(username) ?: return emptyList()
        return playlists.list(userId).mapNotNull { summary ->
            if (playlists.runtimeOwner(summary.id) == username) project(summary.id) else null
        }
    }

    open fun get(id: Int): Playlist? = project(id.toLong())

    open fun getPublic(id: Int): Playlist? = projectPublic(id.toLong())

    open fun files(id: Int, includeNotPresent: Boolean = false): List<MediaFile> = playlists.runtimeTrackIds(id.toLong())
        .mapNotNull { coreId ->
            val mediaId = coreId.toIntChecked()
            mediaFiles.getMediaFile(mediaId)
        }
        .filter { includeNotPresent || it.isPresent }

    open fun readers(id: Int): List<String> = playlists.runtimeReaders(id.toLong())

    open fun addReader(id: Int, username: String) = playlists.runtimeSetReader(id.toLong(), username, true)

    open fun removeReader(id: Int, username: String) = playlists.runtimeSetReader(id.toLong(), username, false)

    open fun importedId(source: String): Int? = playlists.importedBySource(source)?.toIntChecked()

    open fun importedChanged(id: Int): Instant? = playlists.importedSourceChanged(id.toLong())

    open fun adminId(): Long? = playlists.enabledAdminId()

    open fun createImported(ownerId: Long, name: String, source: String, changed: Instant, files: List<MediaFile>): Int =
        playlists.createImported(ownerId, name, source, changed, files.map { requireNotNull(it.id).toLong() }).toIntChecked()

    open fun refreshImported(id: Int, changed: Instant, files: List<MediaFile>): Boolean =
        playlists.refreshImported(id.toLong(), changed, files.map { requireNotNull(it.id).toLong() })

    fun create(playlist: Playlist) {
        val ownerName = requireNotNull(playlist.username) { "Playlist owner is required" }
        val ownerId = requireNotNull(playlists.runtimeUserId(ownerName)) { "Playlist owner does not have a Kordinator account" }
        val created = playlists.create(
            ownerId,
            requireNotNull(playlist.name) { "Playlist name is required" },
            emptyList(),
            visibility = if (playlist.shared) "PUBLIC" else "PRIVATE",
            description = playlist.comment,
        )
        playlist.id = created.id.toIntChecked()
    }

    fun replaceTracks(id: Int, files: List<MediaFile>): Boolean {
        val ownerId = playlists.runtimeOwnerId(id.toLong()) ?: return false
        return playlists.replaceRuntimeTracks(ownerId, id.toLong(), files.map { requireNotNull(it.id).toLong() })
    }

    fun delete(id: Int): Boolean {
        val ownerId = playlists.runtimeOwnerId(id.toLong()) ?: return false
        return playlists.deleteRuntime(ownerId, id.toLong())
    }

    private fun project(id: Long): Playlist? {
        val stored = playlists.getForRuntime(id) ?: return null
        return project(id, stored)
    }

    private fun projectPublic(id: Long): Playlist? {
        val stored = playlists.getPublicForRuntime(id) ?: return null
        return project(id, stored)
    }

    private fun project(id: Long, stored: UserPlaylist): Playlist? {
        val legacyId = id.toIntChecked()
        val tracks = files(legacyId, includeNotPresent = true)
        val importedFrom = playlists.importedSource(id)
        return Playlist(
            legacyId,
            playlists.runtimeOwner(id),
            stored.visibility == "PUBLIC",
            stored.name,
            stored.description,
            tracks.size,
            tracks.sumOf { it.duration ?: 0.0 },
            stored.createdAt,
            stored.updatedAt,
            importedFrom,
        )
    }

    private fun Long.toIntChecked(): Int {
        check(this in 1..Int.MAX_VALUE.toLong()) { "Playlist ID $this cannot be represented by the internal runtime API" }
        return toInt()
    }
}
