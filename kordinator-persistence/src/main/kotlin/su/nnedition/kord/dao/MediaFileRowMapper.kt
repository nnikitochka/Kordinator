package su.nnedition.kord.dao

import su.nnedition.kord.model.ReleaseDate
import su.nnedition.kord.domain.ArtistNames
import su.nnedition.kord.domain.MediaFile
import java.sql.ResultSet

/** Преобразователь строк JDBC для полной проекции медиафайла. */
internal class MediaFileRowMapper : RowMapper<MediaFile> {
    override fun mapRow(rs: ResultSet, rowNum: Int): MediaFile = MediaFile(
        rs.getInt("id"),
        rs.getString("path"),
        rs.getInt("folder_id"),
        MediaFile.MediaType.valueOf(rs.getString("type")),
        rs.getString("format"),
        rs.getString("title"),
        rs.getString("album"),
        rs.getString("artist"),
        rs.getString("album_artist"),
        rs.getInt("disc_number").takeIf { it != 0 },
        rs.getInt("track_number").takeIf { it != 0 },
        rs.getInt("year").takeIf { it != 0 },
        rs.getString("genre"),
        rs.getInt("bit_rate").takeIf { it != 0 },
        rs.getBoolean("variable_bit_rate"),
        rs.getDouble("duration"),
        rs.getLong("file_size").takeIf { it != 0L },
        rs.getInt("width").takeIf { it != 0 },
        rs.getInt("height").takeIf { it != 0 },
        rs.getString("parent_path"),
        rs.getInt("play_count"),
        rs.getTimestamp("last_played")?.toInstant(),
        rs.getString("comment"),
        rs.getTimestamp("created")?.toInstant(),
        rs.getTimestamp("changed")?.toInstant(),
        rs.getTimestamp("last_scanned")?.toInstant(),
        rs.getTimestamp("children_last_updated")?.toInstant(),
        rs.getBoolean("present"),
        rs.getInt("version"),
        rs.getString("mb_release_id"),
        rs.getString("mb_recording_id")
    ).apply {
        albumId = rs.getObject("album_id")?.let { rs.getInt("album_id") }
        releaseDate = ReleaseDate.parse(rs.getString("release_date"))
            ?: ReleaseDate.fromYear(year)
        artists = ArtistNames.decode(rs.getString("artist_names"), artist)
    }
}
