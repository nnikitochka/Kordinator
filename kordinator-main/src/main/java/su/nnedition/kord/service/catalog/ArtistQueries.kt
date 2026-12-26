package su.nnedition.kord.service.catalog

import javax.sql.DataSource
import su.nnedition.kord.domain.ArtistNames
import su.nnedition.kord.service.library.scan.CatalogArtist

internal class ArtistQueries(
    private val coreDataSource: DataSource,
) {
    fun artistPage(
        libraryId: Long?,
        limit: Int,
        offset: Int,
        accessibleLibraryIds: Set<Long>? = null,
        prefix: String? = null,
    ): Pair<List<CatalogArtist>, Long> {
        val folderId = libraryId?.toCoreFolderId()
        val query = prefix?.trim()?.takeIf(String::isNotEmpty)
        val matching = catalogArtists(folderId, accessibleLibraryIds).filter {
            query == null || it.name.contains(query, ignoreCase = true)
        }
        val items = matching.sortedWith(compareBy<CatalogArtist> { it.name.lowercase() }.thenBy { it.name }.thenBy { it.libraryId })
            .drop(offset.coerceAtLeast(0)).take(limit.coerceIn(1, 100))
        return items to matching.size.toLong()
    }

    private fun catalogArtists(folderId: Int?, accessibleLibraryIds: Set<Long>?): List<CatalogArtist> {
        val sql = "SELECT folder_id, artist, album_artist, album, artist_names FROM media_file " +
            "WHERE present AND type IN ('MUSIC', 'AUDIOBOOK') AND (? IS NULL OR folder_id = ?)" +
            libraryScope(accessibleLibraryIds)
        data class Aggregate(val albums: MutableSet<String> = linkedSetOf(), var tracks: Long = 0)
        val aggregates = linkedMapOf<Pair<Int, String>, Aggregate>()
        coreDataSource.connection.use { connection ->
            connection.prepareStatement(sql).use { statement ->
                statement.setObject(1, folderId)
                statement.setObject(2, folderId)
                bindLibraryScope(statement, 3, accessibleLibraryIds)
                statement.executeQuery().use { rows ->
                    while (rows.next()) {
                        val albumOwner = rows.getString("album_artist")?.trim()?.takeIf(String::isNotEmpty)
                        val names = ArtistNames.decode(rows.getString("artist_names"), rows.getString("artist"))
                        names.forEach { rawName ->
                            val name = rawName.trim().takeIf(String::isNotEmpty) ?: return@forEach
                            val aggregate = aggregates.getOrPut(rows.getInt("folder_id") to name) { Aggregate() }
                            aggregate.tracks++
                        }
                        val albumOwnerName = albumOwner ?: rows.getString("artist")?.trim()?.takeIf(String::isNotEmpty)
                        val albumName = rows.getString("album")?.trim()?.takeIf(String::isNotEmpty)
                        if (albumOwnerName != null && albumName != null) {
                            aggregates.getOrPut(rows.getInt("folder_id") to albumOwnerName) { Aggregate() }.albums.add(albumName)
                        }
                    }
                }
            }
        }
        return aggregates.map { (key, value) ->
            CatalogArtist(key.first.toLong(), key.second, value.albums.size.toLong(), value.tracks)
        }
    }
}
