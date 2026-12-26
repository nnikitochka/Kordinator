package su.nnedition.kord.dao.catalog

import java.sql.PreparedStatement
import java.time.LocalDate

/** SQL-аналог ReleaseDate.mostCommon, применяемый перед фильтрацией и пагинацией. */
internal object AlbumReleaseDateSql {
    const val WINDOW_FILTER =
        " AND MAX(release_year) * 10000 + COALESCE(MAX(release_month), 1) * 100 + COALESCE(MAX(release_day), 1) >= ?" +
        " AND MAX(release_year) * 10000 + COALESCE(MAX(release_month), 12) * 100 + COALESCE(MAX(release_day), 31) <= ?"

    const val NEWEST_FIRST = "MAX(release_year) DESC, COALESCE(MAX(release_month), 0) DESC, " +
        "COALESCE(MAX(release_day), 0) DESC, LOWER(album), album, folder_id, album_id"

    fun bindWindow(statement: PreparedStatement, firstIndex: Int, window: ClosedRange<LocalDate>?): Int {
        if (window == null) return firstIndex
        val first = window.start
        val last = window.endInclusive
        // SQL использует 31 как последний ключ сортировки месяца, даже если месяц короче.
        val lastDayKey = if (last.dayOfMonth == last.lengthOfMonth()) 31 else last.dayOfMonth
        statement.setInt(firstIndex, first.year * 10000 + first.monthValue * 100 + first.dayOfMonth)
        statement.setInt(firstIndex + 1, last.year * 10000 + last.monthValue * 100 + lastDayKey)
        return firstIndex + 2
    }

    val ctes: String = buildString {
        append("""
            WITH release_parts AS (
                SELECT album_id, year AS date_year,
                    CASE WHEN CHAR_LENGTH(release_date) >= 7 THEN CAST(SUBSTRING(release_date, 6, 2) AS INTEGER) END AS date_month,
                    CASE WHEN CHAR_LENGTH(release_date) = 10 THEN CAST(SUBSTRING(release_date, 9, 2) AS INTEGER) END AS date_day
                FROM media_file WHERE album_id IS NOT NULL AND present AND type IN ('MUSIC', 'AUDIOBOOK') AND year BETWEEN 1 AND 9999
            ),
        """.trimIndent())
        append(vote("year", ""))
        append(vote("month", "JOIN release_year_winners y ON p.album_id = y.album_id AND p.date_year = y.release_year"))
        append(vote("day", "JOIN release_year_winners y ON p.album_id = y.album_id AND p.date_year = y.release_year " +
            "JOIN release_month_winners m ON p.album_id = m.album_id AND p.date_month = m.release_month"))
        append("""
            album_release_dates AS (
                SELECT y.album_id, y.release_year, m.release_month, d.release_day
                FROM release_year_winners y
                LEFT JOIN release_month_winners m ON y.album_id = m.album_id
                LEFT JOIN release_day_winners d ON y.album_id = d.album_id
            )
        """.trimIndent())
    }

    private fun vote(part: String, parents: String): String = """
        release_${part}_votes AS (
            SELECT p.album_id, p.date_$part AS component, COUNT(*) AS votes
            FROM release_parts p $parents WHERE p.date_$part IS NOT NULL
            GROUP BY p.album_id, p.date_$part
        ),
        release_${part}_winners AS (
            SELECT v.album_id, MAX(v.component) AS release_$part
            FROM release_${part}_votes v
            WHERE NOT EXISTS (
                SELECT 1 FROM release_${part}_votes other
                WHERE other.album_id = v.album_id AND other.votes > v.votes
            )
            GROUP BY v.album_id HAVING COUNT(*) = 1
        ),
    """.trimIndent()
}
