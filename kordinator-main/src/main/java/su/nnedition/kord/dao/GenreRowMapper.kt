package su.nnedition.kord.dao

import su.nnedition.kord.domain.Genre
import java.sql.ResultSet

/** Mapper for aggregated genre rows. */
class GenreRowMapper : RowMapper<Genre> {
    override fun mapRow(rs: ResultSet, rowNum: Int): Genre = Genre(rs.getString(1), rs.getInt(2), rs.getInt(3))
}
