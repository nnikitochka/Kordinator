package su.nnedition.kord.service.catalog

import javax.sql.DataSource
import org.apache.commons.lang3.StringUtils
import su.nnedition.kord.domain.catalog.CatalogGenre

internal class GenreQueries(
    private val coreDataSource: DataSource,
) {
    fun genres(accessibleLibraryIds: Set<Long>?, separators: String): List<CatalogGenre> {
        val rawGenres = coreDataSource.connection.use { connection ->
            connection.prepareStatement(
                "SELECT type, genre FROM media_file WHERE present AND genre IS NOT NULL " +
                    "AND type IN ('ALBUM', 'MUSIC', 'AUDIOBOOK')" + libraryScope(accessibleLibraryIds),
            ).use { statement ->
                bindLibraryScope(statement, 1, accessibleLibraryIds)
                statement.executeQuery().use { rows ->
                    buildList { while (rows.next()) add(rows.getString("type") to rows.getString("genre")) }
                }
            }
        }
        data class Counts(var tracks: Int = 0, var albums: Int = 0)
        val counts = linkedMapOf<String, Counts>()
        rawGenres.forEach { (type, name) ->
            val targets = mutableListOf(name)
            val split = StringUtils.split(name, separators)
            if (split.size > 1) targets += split.map(String::trim).filter(String::isNotBlank)
            targets.forEach { genre ->
                val aggregate = counts.getOrPut(genre) { Counts() }
                if (type == "ALBUM") aggregate.albums++ else aggregate.tracks++
            }
        }
        return counts.map { (name, value) -> CatalogGenre(name, value.tracks, value.albums) }
            .sortedBy { it.name.lowercase() }
    }
}
