package su.nnedition.kord.dao

import su.nnedition.kord.domain.Genre
import java.sql.ResultSet

/** Преобразователь агрегированных строк жанров. */
internal class GenreRowMapper : RowMapper<Genre> {
    override fun mapRow(rs: ResultSet, rowNum: Int): Genre = Genre(rs.getString(1), rs.getInt(2), rs.getInt(3))
}
