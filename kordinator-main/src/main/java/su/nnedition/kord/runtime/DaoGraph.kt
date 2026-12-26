package su.nnedition.kord.runtime

import su.nnedition.kord.dao.AlbumDao
import su.nnedition.kord.dao.ArtistDao
import su.nnedition.kord.dao.CoverArtDao
import su.nnedition.kord.dao.DatabaseDao
import su.nnedition.kord.dao.JdbcHelper
import su.nnedition.kord.dao.MediaFileDao
import su.nnedition.kord.dao.MusicFolderDao
import su.nnedition.kord.dao.TranscodingDao
import su.nnedition.kord.dao.lyrics.LyricsMetadataDao
import su.nnedition.kord.repository.lyrics.LyricsMetadataRepository

/** DAO каталога регистрируются один раз на весь срок жизни графа. */
class DaoGraph internal constructor(jdbc: JdbcHelper) {
    val albumDao = AlbumDao(jdbc)
    val artistDao = ArtistDao(jdbc)
    val coverArtDao = CoverArtDao(jdbc).apply { register() }
    val databaseDao = DatabaseDao(jdbc)
    val mediaFileDao = MediaFileDao(jdbc)
    val musicFolderDao = MusicFolderDao(jdbc).apply { register() }
    val transcodingDao = TranscodingDao(jdbc).apply { register() }
    val lyricsMetadataDao: LyricsMetadataRepository = LyricsMetadataDao(jdbc.getDataSource())
}
