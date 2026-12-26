package su.nnedition.kord.dao

import su.nnedition.kord.domain.Album
import java.sql.ResultSet

/** Преобразует строки таблицы альбомов без зависимости от Spring JDBC. */
internal class AlbumRowMapper : RowMapper<Album> {
    override fun mapRow(rs: ResultSet, rowNum: Int): Album = Album(
        rs.getInt("id"),
        rs.getString("path"),
        rs.getString("name"),
        rs.getString("artist"),
        rs.getInt("song_count"),
        rs.getDouble("duration"),
        rs.getInt("year").takeIf { it != 0 },
        rs.getString("genre"),
        rs.getInt("play_count"),
        rs.getTimestamp("last_played")?.toInstant(),
        rs.getString("comment"),
        rs.getTimestamp("created")?.toInstant(),
        rs.getTimestamp("last_scanned")?.toInstant(),
        rs.getBoolean("present"),
        rs.getInt("folder_id"),
        rs.getString("mb_release_id")
    )
}
