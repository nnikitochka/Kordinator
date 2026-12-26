package su.nnedition.kord.dao.catalog

import javax.sql.DataSource
import su.nnedition.kord.domain.catalog.CatalogArtist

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
        val matching = catalogArtists(folderId, accessibleLibraryIds, null).filter {
            query == null || it.name.contains(query, ignoreCase = true)
        }
        val items = matching.sortedWith(compareBy<CatalogArtist> { it.name.lowercase() }.thenBy { it.name }.thenBy { it.libraryId })
            .drop(offset.coerceAtLeast(0)).take(limit.coerceIn(1, 100))
        return items to matching.size.toLong()
    }

    fun artist(id: Long, scope: Set<Long>?): CatalogArtist? = catalogArtists(null, scope, id).singleOrNull()

    private fun catalogArtists(folderId: Int?, scope: Set<Long>?, artistId: Long?): List<CatalogArtist> {
        val sql = """
            SELECT a.id, a.folder_id, a.name, COUNT(c.performer_order) AS track_count,
                   COUNT(DISTINCT CASE WHEN c.album_owner THEN m.album_id END) AS album_count
            FROM artist a
            JOIN media_file_artist c ON c.artist_id = a.id
            JOIN media_file m ON m.id = c.track_id AND m.folder_id = a.folder_id
            WHERE m.present AND m.type IN ('MUSIC', 'AUDIOBOOK')
        """.trimIndent() + (if (folderId == null) "" else " AND a.folder_id = ?") +
            (if (artistId == null) "" else " AND a.id = ?") + libraryScope(scope, "a.") +
            " GROUP BY a.id, a.folder_id, a.name"
        return coreDataSource.connection.use { connection ->
            connection.prepareStatement(sql).use { statement ->
                var index = 1
                if (folderId != null) statement.setInt(index++, folderId)
                if (artistId != null) statement.setLong(index++, artistId)
                bindLibraryScope(statement, index, scope)
                statement.executeQuery().use { rows ->
                    buildList {
                        while (rows.next()) add(
                            CatalogArtist(
                                rows.getLong("id"), rows.getLong("folder_id"), rows.getString("name"),
                                rows.getLong("album_count"), rows.getLong("track_count"),
                            )
                        )
                    }
                }
            }
        }
    }
}
