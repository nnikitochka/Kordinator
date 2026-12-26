package su.nnedition.kord.service.catalog

import java.sql.PreparedStatement
import java.sql.ResultSet
import javax.sql.DataSource
import su.nnedition.kord.domain.ArtistNames
import su.nnedition.kord.model.ReleaseDate
import su.nnedition.kord.service.library.scan.CatalogTrack

internal class TrackQueries(
    private val coreDataSource: DataSource,
) {
    fun tracks(
        libraryId: Long?,
        query: String?,
        limit: Int,
        offset: Int,
        accessibleLibraryIds: Set<Long>? = null,
        genre: String? = null,
    ): List<CatalogTrack> {
        val safeLimit = limit.coerceIn(1, 200)
        val safeOffset = offset.coerceAtLeast(0)
        val filter = TrackFilter(libraryId, query, genre, accessibleLibraryIds)
        val sql = "SELECT $TRACK_COLUMNS " + filter.sql + " " +
            "ORDER BY LOWER(COALESCE(artist, '')), LOWER(COALESCE(album, '')), LOWER(COALESCE(title, '')), id " +
            "LIMIT ? OFFSET ?"
        return coreDataSource.connection.use { connection ->
            connection.prepareStatement(sql).use { statement ->
                val nextParameter = filter.bind(statement)
                statement.setInt(nextParameter, safeLimit)
                statement.setInt(nextParameter + 1, safeOffset)
                statement.executeQuery().use { result -> buildList { while (result.next()) add(result.toCatalogTrack()) } }
            }
        }
    }

    fun countTracks(
        libraryId: Long?,
        query: String?,
        accessibleLibraryIds: Set<Long>? = null,
        genre: String? = null,
    ): Long {
        val filter = TrackFilter(libraryId, query, genre, accessibleLibraryIds)
        val sql = "SELECT COUNT(*) " + filter.sql
        return coreDataSource.connection.use { connection ->
            connection.prepareStatement(sql).use { statement ->
                filter.bind(statement)
                statement.executeQuery().use { rows -> rows.next(); rows.getLong(1) }
            }
        }
    }

    private class TrackFilter(
        libraryId: Long?,
        query: String?,
        private val genre: String?,
        private val accessibleLibraryIds: Set<Long>?,
    ) {
        private val folderId = libraryId?.toCoreFolderId()
        private val pattern = query?.trim()?.takeIf(String::isNotEmpty)?.lowercase()?.let { "%$it%" }

        val sql = "FROM media_file WHERE present AND type IN ('MUSIC', 'AUDIOBOOK') " +
            "AND (? IS NULL OR folder_id = ?) AND (? IS NULL OR LOWER(COALESCE(title, '')) LIKE ? " +
            "OR LOWER(COALESCE(artist, '')) LIKE ? OR LOWER(COALESCE(album, '')) LIKE ? " +
            "OR LOWER(COALESCE(CAST(artist_names AS VARCHAR), '')) LIKE ?) " +
            "AND (? IS NULL OR genre = ?)" + libraryScope(accessibleLibraryIds)

        fun bind(statement: PreparedStatement): Int {
            statement.setObject(1, folderId)
            statement.setObject(2, folderId)
            for (index in 3..7) statement.setString(index, pattern)
            statement.setString(8, genre)
            statement.setString(9, genre)
            return bindLibraryScope(statement, 10, accessibleLibraryIds)
        }
    }

    fun track(trackId: Long, accessibleLibraryIds: Set<Long>? = null): CatalogTrack? {
        return coreDataSource.connection.use { connection ->
            connection.prepareStatement(
                "SELECT $TRACK_COLUMNS FROM media_file WHERE id = ? AND present AND type IN ('MUSIC', 'AUDIOBOOK')" +
                    libraryScope(accessibleLibraryIds),
            ).use { statement ->
                statement.setLong(1, trackId)
                bindLibraryScope(statement, 2, accessibleLibraryIds)
                statement.executeQuery().use { rows -> if (rows.next()) rows.toCatalogTrack() else null }
            }
        }
    }

    fun tracksByCoreIds(coreTrackIds: List<Long>, accessibleLibraryIds: Set<Long>? = null): List<CatalogTrack> {
        if (coreTrackIds.isEmpty()) return emptyList()
        val coreTracks = coreTrackIds.distinct().chunked(500).flatMap { ids ->
            val placeholders = ids.joinToString(",") { "?" }
            coreDataSource.connection.use { connection ->
                connection.prepareStatement(
                    "SELECT $TRACK_COLUMNS FROM media_file WHERE present AND type IN ('MUSIC', 'AUDIOBOOK') " +
                        "AND id IN ($placeholders)" + libraryScope(accessibleLibraryIds),
                ).use { statement ->
                    ids.forEachIndexed { index, id -> statement.setLong(index + 1, id) }
                    bindLibraryScope(statement, ids.size + 1, accessibleLibraryIds)
                    statement.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.toCatalogTrack()) } }
                }
            }
        }.associateBy { it.id }
        return coreTrackIds.mapNotNull { id -> coreTracks[id] }
    }

    fun tracksByRelativePaths(paths: Set<String>, accessibleLibraryIds: Set<Long>? = null): Map<String, List<CatalogTrack>> {
        if (paths.isEmpty()) return emptyMap()
        return paths.toList().chunked(400).flatMap { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val sql = "SELECT $TRACK_COLUMNS FROM media_file WHERE present AND type IN ('MUSIC', 'AUDIOBOOK') " +
                "AND path IN ($placeholders)" + libraryScope(accessibleLibraryIds)
            coreDataSource.connection.use { connection ->
                connection.prepareStatement(sql).use { statement ->
                    chunk.forEachIndexed { index, path -> statement.setString(index + 1, path) }
                    bindLibraryScope(statement, chunk.size + 1, accessibleLibraryIds)
                    statement.executeQuery().use { rows ->
                        buildList {
                            while (rows.next()) {
                                add(rows.toCatalogTrack())
                            }
                        }
                    }
                }
            }
        }.groupBy { it.relativePath }
    }

    fun tracksForAlbum(libraryId: Long, album: String, accessibleLibraryIds: Set<Long>? = null): List<CatalogTrack> = tracksForCatalogEntry(
        libraryId,
        "album = ?",
        album,
        accessibleLibraryIds,
    )

    fun tracksForArtist(libraryId: Long, artist: String, accessibleLibraryIds: Set<Long>? = null): List<CatalogTrack> = tracksForCatalogEntry(
        libraryId,
        "1 = 1",
        artist,
        accessibleLibraryIds,
        matchAll = true,
    ).filter { track ->
        track.artists.any { it.equals(artist, ignoreCase = true) }
    }

    fun tracksForAlbumOwner(libraryId: Long, artist: String, accessibleLibraryIds: Set<Long>? = null): List<CatalogTrack> =
        tracksForCatalogEntry(
            libraryId,
            "COALESCE(NULLIF(TRIM(album_artist), ''), TRIM(artist)) = ?",
            artist,
            accessibleLibraryIds,
        )

    private fun tracksForCatalogEntry(
        libraryId: Long,
        predicate: String,
        value: String,
        accessibleLibraryIds: Set<Long>?,
        matchAll: Boolean = false,
    ): List<CatalogTrack> {
        val sql = "SELECT $TRACK_COLUMNS FROM media_file WHERE folder_id = ? AND present " +
            "AND type IN ('MUSIC', 'AUDIOBOOK') AND $predicate" + libraryScope(accessibleLibraryIds) + " " +
            "ORDER BY COALESCE(disc_number, 0), COALESCE(track_number, 0), LOWER(COALESCE(title, '')), id"
        return coreDataSource.connection.use { connection ->
            connection.prepareStatement(sql).use { statement ->
                statement.setLong(1, libraryId)
                if (!matchAll) statement.setString(2, value)
                bindLibraryScope(statement, if (matchAll) 2 else 3, accessibleLibraryIds)
                statement.executeQuery().use { result -> buildList { while (result.next()) add(result.toCatalogTrack()) } }
            }
        }
    }

    private fun ResultSet.toCatalogTrack() = CatalogTrack(
        getLong("id"), getLong("folder_id"), getString("path"), getString("title") ?: getString("path").substringAfterLast('/'),
        getString("artist"), getString("album"), getString("album_artist"),
        getObject("disc_number")?.let { getInt("disc_number") }, getObject("track_number")?.let { getInt("track_number") },
        getObject("year")?.let { getInt("year") }, getString("genre"), getDouble("duration").toInt().coerceAtLeast(0),
        getLong("file_size"), getTimestamp("changed")?.toInstant(),
        ReleaseDate.parse(getString("release_date"))
            ?: ReleaseDate.fromYear(getObject("year")?.let { getInt("year") }),
        getString("accent_color"),
        ArtistNames.decode(getString("artist_names"), getString("artist")),
    )

    private companion object {
        const val TRACK_COLUMNS = "id, folder_id, path, title, artist, album, album_artist, disc_number, " +
            "track_number, year, genre, duration, file_size, changed, release_date, artist_names, " +
            "(SELECT ca.accent_color FROM cover_art ca WHERE ca.entity_id = media_file.id " +
            "AND ca.entity_type = 'MEDIA_FILE') AS accent_color"
    }
}
