package su.nnedition.kord.service

import su.nnedition.kord.domain.catalog.CatalogAlbum
import su.nnedition.kord.domain.catalog.CatalogArtist
import su.nnedition.kord.domain.catalog.CatalogTrack
import su.nnedition.kord.repository.user.FavoriteRepository

/** Хранит избранные треки каждого пользователя для Ktor API. */
class FavoriteService(
    private val favorites: FavoriteRepository,
    private val mediaCatalog: MediaCatalogService,
) {
    fun list(userId: Long, limit: Int, offset: Int, accessibleLibraryIds: Set<Long>? = null): List<CatalogTrack> {
        val safeLimit = limit.coerceIn(1, 100)
        val safeOffset = offset.coerceAtLeast(0)
        val coreTrackIds = favorites.trackIds(userId, ordered = true)
        return mediaCatalog.tracksByCoreIds(coreTrackIds, accessibleLibraryIds).drop(safeOffset).take(safeLimit)
    }

    fun count(userId: Long, accessibleLibraryIds: Set<Long>? = null): Long {
        val trackIds = favorites.trackIds(userId, ordered = false)
        return mediaCatalog.tracksByCoreIds(trackIds, accessibleLibraryIds).size.toLong()
    }

    fun set(userId: Long, trackId: Long, favorite: Boolean, accessibleLibraryIds: Set<Long>? = null): Boolean {
        if (mediaCatalog.track(trackId, accessibleLibraryIds) == null) return false
        return favorites.setTrack(userId, trackId, favorite)
    }

    fun albums(userId: Long, accessibleLibraryIds: Set<Long>? = null): List<CatalogAlbum> =
        favorites.albumIds(userId).mapNotNull { mediaCatalog.album(it, accessibleLibraryIds) }

    fun artists(userId: Long, accessibleLibraryIds: Set<Long>? = null): List<CatalogArtist> =
        favorites.artists(userId)
            .filter { accessibleLibraryIds == null || it.libraryId in accessibleLibraryIds }
            .mapNotNull { (libraryId, name) -> mediaCatalog.artist(libraryId, name, accessibleLibraryIds) }

    fun setAlbum(userId: Long, albumId: Long, favorite: Boolean, accessibleLibraryIds: Set<Long>? = null): Boolean {
        require(albumId >= 0) { "Album ID must be non-negative" }
        if (mediaCatalog.album(albumId, accessibleLibraryIds) == null) return false
        return favorites.setAlbum(userId, albumId, favorite)
    }

    fun setArtist(userId: Long, libraryId: Long, name: String, favorite: Boolean, accessibleLibraryIds: Set<Long>? = null): Boolean {
        require(libraryId >= 0) { "Library ID must be non-negative" }
        require(name.isNotBlank() && name.length <= MAX_CATALOG_NAME_LENGTH) { "Catalog name must contain 1 to $MAX_CATALOG_NAME_LENGTH characters" }
        if (favorite && (accessibleLibraryIds?.contains(libraryId) == false || mediaCatalog.artist(libraryId, name, accessibleLibraryIds) == null)) return false
        return favorites.setArtist(userId, libraryId, name, favorite)
    }

    private companion object {
        const val MAX_CATALOG_NAME_LENGTH = 512
    }
}
