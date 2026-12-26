package su.nnedition.kord.dao

import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder

/** Операции поиска медиафайлов только для чтения, используемые публичным фасадом DAO. */
internal class MediaFileDaoRead(jdbcHelper: JdbcHelper) : AbstractDao(jdbcHelper) {
    private val rowMapper = MediaFileRowMapper()
    private val musicFileInfoRowMapper = MusicFileInfoRowMapper()

    fun getMediaFile(path: String, folderId: Int): MediaFile? =
        queryOne("select ${MediaFileDaoSql.QUERY_COLUMNS} from media_file where path=? and folder_id=?", rowMapper, path, folderId)

    fun getMediaFile(id: Int): MediaFile? =
        queryOne("select ${MediaFileDaoSql.QUERY_COLUMNS} from media_file where id=?", rowMapper, id)

    fun getMediaFilesByRelativePath(path: String): List<MediaFile> =
        query("select ${MediaFileDaoSql.QUERY_COLUMNS} from media_file where path=?", rowMapper, path)

    fun getChildrenOf(path: String, folderId: Int, onlyPresent: Boolean): List<MediaFile> = query(
        "select ${MediaFileDaoSql.QUERY_COLUMNS} from media_file where parent_path=? and folder_id=?" +
            if (onlyPresent) " and present" else "",
        rowMapper, path, folderId
    )

    fun getSongsForAlbum(artist: String, album: String): List<MediaFile> = query(
        "select ${MediaFileDaoSql.QUERY_COLUMNS} from media_file where album_artist=? and album=? and present " +
            "and type in (?,?) order by disc_number, track_number",
        rowMapper, artist, album, MediaFile.MediaType.MUSIC.name, MediaFile.MediaType.AUDIOBOOK.name
    )

    fun getVideos(count: Int, offset: Int, musicFolders: List<MusicFolder>): List<MediaFile> {
        if (musicFolders.isEmpty()) return emptyList()
        val args = mapOf(
            "type" to MediaFile.MediaType.VIDEO.name,
            "folders" to MusicFolder.toIdList(musicFolders),
            "count" to count,
            "offset" to offset
        )
        return namedQuery(
            "select ${MediaFileDaoSql.QUERY_COLUMNS} from media_file where type = :type and present and folder_id in (:folders)" +
                " order by title limit :count offset :offset",
            rowMapper, args
        )
    }

    fun getAudioFiles(count: Int, offset: Int, musicFolders: List<MusicFolder>): List<MediaFile> {
        if (musicFolders.isEmpty()) return emptyList()
        val args = mapOf(
            "types" to listOf(MediaFile.MediaType.MUSIC.name, MediaFile.MediaType.AUDIOBOOK.name),
            "folders" to MusicFolder.toIdList(musicFolders),
            "count" to count,
            "offset" to offset,
        )
        return namedQuery(
            "select ${MediaFileDaoSql.QUERY_COLUMNS} from media_file where type in (:types) and present and folder_id in (:folders) " +
                "order by folder_id, parent_path, path limit :count offset :offset",
            rowMapper, args,
        )
    }

    fun getArtistByName(name: String, musicFolders: List<MusicFolder>): MediaFile? {
        if (musicFolders.isEmpty()) return null
        val args = mapOf(
            "type" to MediaFile.MediaType.DIRECTORY.name,
            "name" to name,
            "folders" to MusicFolder.toIdList(musicFolders)
        )
        return namedQueryOne(
            "select ${MediaFileDaoSql.QUERY_COLUMNS} from media_file where type = :type and artist = :name " +
                "and present and folder_id in (:folders)", rowMapper, args
        )
    }

    fun getMusicFileInfo(path: String): MediaFile? = queryOne(
        "select play_count, last_played, comment from music_file_info where path=?", musicFileInfoRowMapper, path
    )

    fun getMediaFileCount(folderId: Int?): Int =
        queryForInt("select count(*) from media_file where folder_id=?", 0, folderId) ?: 0

    fun getAudioTrackCount(folderId: Int): Int = queryForInt(
        "select count(*) from media_file where folder_id=? and present and type in (?,?)",
        0,
        folderId,
        MediaFile.MediaType.MUSIC.name,
        MediaFile.MediaType.AUDIOBOOK.name,
    ) ?: 0
}
