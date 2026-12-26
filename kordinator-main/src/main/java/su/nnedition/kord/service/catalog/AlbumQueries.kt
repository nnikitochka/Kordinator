package su.nnedition.kord.service.catalog

import java.sql.PreparedStatement
import java.time.LocalDate
import javax.sql.DataSource
import su.nnedition.kord.model.ReleaseDate
import su.nnedition.kord.service.library.scan.CatalogAlbum

internal class AlbumQueries(
    private val coreDataSource: DataSource,
    private val ratingsDataSource: DataSource,
) {
    fun albums(
        libraryId: Long?,
        limit: Int,
        offset: Int,
        accessibleLibraryIds: Set<Long>? = null,
        sort: String = "name",
        genre: String? = null,
        fromYear: Int? = null,
        toYear: Int? = null,
        releaseWindow: ClosedRange<LocalDate>? = null,
    ): List<CatalogAlbum> {
        val filter = AlbumFilter(libraryId, accessibleLibraryIds, genre, fromYear, toYear, releaseWindow)
        require(sort in ALBUM_SORTS) { "Unsupported album sort" }
        require((fromYear == null) == (toYear == null)) { "Both year bounds must be provided" }
        require(fromYear == null || fromYear <= requireNotNull(toYear)) { "Year range is reversed" }
        if (releaseWindow == null && sort == "highest-rated") {
            return albumsByRating(libraryId, limit, offset, accessibleLibraryIds, genre, fromYear, toYear)
        }
        val order = if (releaseWindow == null) albumOrder(sort) else AlbumReleaseDateSql.NEWEST_FIRST
        val sql = AlbumReleaseDateSql.ctes + " SELECT folder_id, album, MAX(COALESCE(NULLIF(TRIM(album_artist), ''), TRIM(artist))) AS album_artist, " +
            "MAX(release_year) AS year, MAX(release_month) AS release_month, MAX(release_day) AS release_day, MAX(genre) AS genre, COUNT(*) AS track_count, " +
            "CAST(SUM(COALESCE(duration, 0)) AS BIGINT) AS duration_seconds " + filter.sql + " ORDER BY $order LIMIT ? OFFSET ?"
        return coreDataSource.connection.use { connection ->
            connection.prepareStatement(sql).use { statement ->
                val nextParameter = filter.bind(statement)
                statement.setInt(nextParameter, limit.coerceIn(1, 100))
                statement.setInt(nextParameter + 1, offset.coerceAtLeast(0))
                statement.executeQuery().use { rows ->
                    buildList {
                        while (rows.next()) add(
                            CatalogAlbum(
                                rows.getLong("folder_id"), rows.getString("album"), rows.getString("album_artist"),
                                rows.getObject("year")?.let { rows.getInt("year") }, rows.getString("genre"),
                                rows.getLong("track_count"), rows.getLong("duration_seconds"),
                                rows.getObject("year")?.let {
                                    ReleaseDate(
                                        rows.getInt("year"), rows.getObject("release_month")?.let { rows.getInt("release_month") },
                                        rows.getObject("release_day")?.let { rows.getInt("release_day") },
                                    )
                                },
                            ),
                        )
                    }
                }
            }
        }
    }

    fun countAlbums(
        libraryId: Long?,
        accessibleLibraryIds: Set<Long>? = null,
        genre: String? = null,
        fromYear: Int? = null,
        toYear: Int? = null,
        releaseWindow: ClosedRange<LocalDate>? = null,
    ): Long {
        val filter = AlbumFilter(libraryId, accessibleLibraryIds, genre, fromYear, toYear, releaseWindow)
        require((fromYear == null) == (toYear == null)) { "Both year bounds must be provided" }
        require(fromYear == null || fromYear <= requireNotNull(toYear)) { "Year range is reversed" }
        val sql = AlbumReleaseDateSql.ctes + " SELECT COUNT(*) FROM (SELECT folder_id, album " + filter.sql + ") catalog_albums"
        return coreDataSource.connection.use { connection ->
            connection.prepareStatement(sql).use { statement ->
                filter.bind(statement)
                statement.executeQuery().use { rows -> rows.next(); rows.getLong(1) }
            }
        }
    }

    private class AlbumFilter(
        libraryId: Long?,
        private val accessibleLibraryIds: Set<Long>?,
        private val genre: String?,
        private val fromYear: Int?,
        private val toYear: Int?,
        private val releaseWindow: ClosedRange<LocalDate>?,
    ) {
        private val folderId = libraryId?.toCoreFolderId()
        val sql = "FROM media_file LEFT JOIN album_release_dates USING (folder_id, album) " +
            "WHERE present AND type IN ('MUSIC', 'AUDIOBOOK') AND (? IS NULL OR folder_id = ?) " +
            "AND album IS NOT NULL AND TRIM(album) <> ''" + libraryScope(accessibleLibraryIds) + " " +
            "GROUP BY folder_id, album HAVING (? IS NULL OR MAX(genre) = ?) " +
            "AND (? IS NULL OR MAX(release_year) >= ?) AND (? IS NULL OR MAX(release_year) <= ?)" +
            (if (releaseWindow == null) "" else AlbumReleaseDateSql.WINDOW_FILTER)

        fun bind(statement: PreparedStatement): Int {
            statement.setObject(1, folderId)
            statement.setObject(2, folderId)
            var nextParameter = bindLibraryScope(statement, 3, accessibleLibraryIds)
            statement.setString(nextParameter++, genre)
            statement.setString(nextParameter++, genre)
            statement.setObject(nextParameter++, fromYear)
            statement.setObject(nextParameter++, fromYear)
            statement.setObject(nextParameter++, toYear)
            statement.setObject(nextParameter++, toYear)
            return AlbumReleaseDateSql.bindWindow(statement, nextParameter, releaseWindow)
        }
    }

    private fun albumOrder(sort: String): String = when (sort) {
        "name" -> "LOWER(album), album, folder_id"
        "artist" -> "LOWER(album_artist), album_artist, LOWER(album), album, folder_id"
        "year" -> "MAX(release_year), LOWER(album), album, folder_id"
        "newest" -> "MAX(created) DESC, LOWER(album), album, folder_id"
        "most-played" -> "SUM(COALESCE(play_count, 0)) DESC, LOWER(album), album, folder_id"
        "recently-played" -> "MAX(last_played) DESC, LOWER(album), album, folder_id"
        "random" -> when (coreDataSource.connection.use { it.metaData.databaseProductName.lowercase() }) {
            "hsql database engine", "h2" -> "RAND()"
            "postgresql" -> "RANDOM()"
            "mysql", "mariadb" -> "RAND()"
            else -> throw IllegalArgumentException("Random album ordering is not supported by this database")
        }
        "highest-rated" -> error("Highest-rated albums use user rating data")
        else -> error("Unsupported album sort")
    }

    private fun albumsByRating(
        libraryId: Long?,
        limit: Int,
        offset: Int,
        accessibleLibraryIds: Set<Long>?,
        genre: String?,
        fromYear: Int?,
        toYear: Int?,
    ): List<CatalogAlbum> {
        val total = countAlbums(libraryId, accessibleLibraryIds, genre, fromYear, toYear)
        val candidates = buildList {
            var currentOffset = 0
            while (currentOffset < total) {
                val pageSize = minOf(ALBUM_PAGE_SIZE, (total - currentOffset).toInt())
                addAll(albums(
                    libraryId, pageSize, currentOffset, accessibleLibraryIds,
                    "name", genre, fromYear, toYear,
                ))
                currentOffset += pageSize
            }
        }
        if (candidates.isEmpty()) return emptyList()

        val libraryFilter = when {
            accessibleLibraryIds == null -> ""
            accessibleLibraryIds.isEmpty() -> " WHERE 1 = 0"
            else -> " WHERE library_id IN (${accessibleLibraryIds.joinToString(",") { "?" }})"
        }
        val ratings = ratingsDataSource.connection.use { connection ->
            connection.prepareStatement(
                "SELECT library_id, album_name, AVG(rating) AS average_rating FROM album_rating" +
                    libraryFilter + " GROUP BY library_id, album_name",
            ).use { statement ->
                accessibleLibraryIds?.sorted()?.forEachIndexed { index, id -> statement.setLong(index + 1, id) }
                statement.executeQuery().use { rows ->
                    buildMap {
                        while (rows.next()) {
                            put(rows.getLong("library_id") to rows.getString("album_name"), rows.getDouble("average_rating"))
                        }
                    }
                }
            }
        }
        return candidates.sortedWith(
            compareByDescending<CatalogAlbum> { ratings[it.libraryId to it.name] ?: -1.0 }
                .thenBy { it.name.lowercase() }.thenBy { it.libraryId },
        ).drop(offset.coerceAtLeast(0)).take(limit.coerceIn(1, 100))
    }

    private companion object {
        val ALBUM_SORTS = setOf(
            "name", "artist", "year", "newest", "most-played", "recently-played", "random", "highest-rated",
        )
        const val ALBUM_PAGE_SIZE = 100
    }
}
