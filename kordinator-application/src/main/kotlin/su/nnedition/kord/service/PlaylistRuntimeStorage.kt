package su.nnedition.kord.service

import su.nnedition.kord.domain.playlist.UserPlaylist
import su.nnedition.kord.repository.media.MediaFileRepository
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.Playlist

/** Проекция для совместимости с базовой средой выполнения; записи плейлистов и упорядоченные треки находятся в хранилище Kordinator. */
open class PlaylistRuntimeStorage(
    private val playlists: UserPlaylistService,
    private val mediaFiles: MediaFileRepository,
) {
    open fun get(id: Int): Playlist? = project(id.toLong())

    open fun files(id: Int, includeNotPresent: Boolean = false): List<MediaFile> = playlists.runtimeTrackIds(id.toLong())
        .mapNotNull { coreId ->
            val mediaId = coreId.toIntChecked()
            mediaFiles.getMediaFile(mediaId)
        }
        .filter { includeNotPresent || it.isPresent }

    private fun project(id: Long): Playlist? {
        val stored = playlists.getForRuntime(id) ?: return null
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
