package su.nnedition.kord.dao

import java.sql.ResultSet
import java.sql.SQLException

/** Преобразует строку результата JDBC в объект результата. */
fun interface RowMapper<T> {
    @Throws(SQLException::class)
    fun mapRow(rs: ResultSet, rowNum: Int): T
}
