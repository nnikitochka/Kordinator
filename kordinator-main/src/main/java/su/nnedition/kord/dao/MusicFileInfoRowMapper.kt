package su.nnedition.kord.dao

import su.nnedition.kord.domain.MediaFile
import java.sql.ResultSet

/** Mapper for the optional play-count information projection. */
class MusicFileInfoRowMapper : RowMapper<MediaFile> {
    override fun mapRow(rs: ResultSet, rowNum: Int): MediaFile = MediaFile().apply {
        playCount = rs.getInt(1)
        lastPlayed = rs.getTimestamp(2)?.toInstant()
        comment = rs.getString(3)
    }
}
