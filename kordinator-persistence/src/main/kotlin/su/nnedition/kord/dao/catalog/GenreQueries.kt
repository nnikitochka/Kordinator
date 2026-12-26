package su.nnedition.kord.dao.catalog

import javax.sql.DataSource
import org.apache.commons.lang3.StringUtils
import su.nnedition.kord.domain.catalog.CatalogGenre

internal class GenreQueries(
    private val coreDataSource: DataSource,
) {
    fun list(accessibleLibraryIds: Set<Long>?, separators: String): List<CatalogGenre> {
        data class Counts(var tracks: Int = 0, val albums: MutableSet<Int> = mutableSetOf())
        val counts = linkedMapOf<String, Counts>()
        coreDataSource.connection.use { connection ->
            connection.prepareStatement(
                "SELECT album_id, genre FROM media_file WHERE present AND genre IS NOT NULL " +
                    "AND type IN ('MUSIC', 'AUDIOBOOK')" + libraryScope(accessibleLibraryIds),
            ).use { statement ->
                bindLibraryScope(statement, 1, accessibleLibraryIds)
                statement.executeQuery().use { rows ->
                    while (rows.next()) {
                        val albumId = rows.getObject("album_id")?.let { rows.getInt("album_id") }
                        for (genre in genres(rows.getString("genre"), separators)) {
                            val aggregate = counts.getOrPut(genre) { Counts() }
                            aggregate.tracks++
                            if (albumId != null) aggregate.albums.add(albumId)
                        }
                    }
                }
            }
        }
        return counts.map { (name, value) -> CatalogGenre(name, value.tracks, value.albums.size) }
            .sortedBy { it.name.lowercase() }
    }

    private fun genres(name: String, separators: String): Set<String> = buildSet {
        add(name)
        val split = StringUtils.split(name, separators)
        if (split.size > 1) addAll(split.map(String::trim).filter(String::isNotBlank))
    }
}
