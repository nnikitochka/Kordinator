package su.nnedition.kord.dao.catalog

import java.sql.PreparedStatement
import java.sql.ResultSet
import javax.sql.DataSource
import su.nnedition.kord.model.ReleaseDate
import su.nnedition.kord.domain.catalog.CatalogTrack

internal class TrackQueries(
    private val coreDataSource: DataSource,
) {
    fun list(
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
                statement.readTracks()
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
                statement.readTracks().singleOrNull()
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
                    statement.readTracks()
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
                    statement.readTracks()
                }
            }
        }.groupBy { it.relativePath }
    }

    fun tracksForAlbum(albumId: Long, accessibleLibraryIds: Set<Long>?): List<CatalogTrack> =
        tracksForCatalogEntry("album_id = ?", albumId, accessibleLibraryIds)

    fun tracksForArtist(artistId: Long, accessibleLibraryIds: Set<Long>?): List<CatalogTrack> =
        tracksForCatalogEntry(
            "id IN (SELECT track_id FROM media_file_artist WHERE artist_id = ? AND performer_order IS NOT NULL)",
            artistId, accessibleLibraryIds,
        )

    fun tracksForAlbumOwner(artistId: Long, accessibleLibraryIds: Set<Long>?): List<CatalogTrack> =
        tracksForCatalogEntry(
            "id IN (SELECT track_id FROM media_file_artist WHERE artist_id = ? AND album_owner)",
            artistId, accessibleLibraryIds,
        )

    private fun tracksForCatalogEntry(
        predicate: String,
        id: Long,
        accessibleLibraryIds: Set<Long>?,
    ): List<CatalogTrack> {
        val sql = "SELECT $TRACK_COLUMNS FROM media_file WHERE present AND type IN ('MUSIC', 'AUDIOBOOK') " +
            "AND $predicate" + libraryScope(accessibleLibraryIds) + " " +
            "ORDER BY COALESCE(disc_number, 0), COALESCE(track_number, 0), LOWER(COALESCE(title, '')), id"
        return coreDataSource.connection.use { connection ->
            connection.prepareStatement(sql).use { statement ->
                statement.setLong(1, id)
                bindLibraryScope(statement, 2, accessibleLibraryIds)
                statement.readTracks()
            }
        }
    }

    private fun PreparedStatement.readTracks(): List<CatalogTrack> {
        val tracks = executeQuery().use { rows -> buildList { while (rows.next()) add(rows.toCatalogTrack()) } }
        return tracks.chunked(500).flatMap { batch ->
            val ids = batch.joinToString(",") { "?" }
            val sql = "SELECT c.track_id, c.artist_id, a.name, a.folder_id, c.performer_order, c.album_owner " +
                "FROM media_file_artist c JOIN artist a ON a.id = c.artist_id " +
                "WHERE c.track_id IN ($ids) ORDER BY c.track_id, c.performer_order"
            val libraries = batch.associate { it.id to it.libraryId }
            val performers = mutableMapOf<Long, MutableList<Pair<Long, String>>>()
            val owners = mutableMapOf<Long, Long>()
            connection.prepareStatement(sql).use { credits ->
                batch.forEachIndexed { index, track -> credits.setLong(index + 1, track.id) }
                credits.executeQuery().use { rows ->
                    while (rows.next()) {
                        val trackId = rows.getLong("track_id")
                        if (rows.getLong("folder_id") != libraries[trackId]) continue
                        val artistId = rows.getLong("artist_id")
                        if (rows.getObject("performer_order") != null) {
                            performers.getOrPut(trackId) { mutableListOf() }.add(artistId to rows.getString("name"))
                        }
                        if (rows.getBoolean("album_owner")) owners[trackId] = artistId
                    }
                }
            }
            batch.map { track ->
                val artists = performers[track.id].orEmpty()
                track.copy(
                    artists = artists.map { it.second }, artistIds = artists.map { it.first },
                    albumArtistId = owners[track.id],
                )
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
        emptyList(),
        getObject("album_id")?.let { getLong("album_id") },
    )

    private companion object {
        const val TRACK_COLUMNS = "id, folder_id, path, title, artist, album, album_artist, album_id, disc_number, " +
            "track_number, year, genre, duration, file_size, changed, release_date, " +
            "(SELECT ca.accent_color FROM cover_art ca WHERE ca.entity_id = media_file.id " +
            "AND ca.entity_type = 'MEDIA_FILE') AS accent_color"
    }
}
