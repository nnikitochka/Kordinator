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
import su.nnedition.kord.repository.media.AlbumRepository
import su.nnedition.kord.repository.media.ArtistRepository
import su.nnedition.kord.repository.media.MediaFileRepository
import su.nnedition.kord.repository.media.MusicFolderRepository
import su.nnedition.kord.repository.media.CoverArtRepository
import su.nnedition.kord.repository.playback.TranscodingRepository

/** DAO каталога регистрируются один раз на весь срок жизни графа. */
class DaoGraph internal constructor(jdbc: JdbcHelper) {
    val albumDao: AlbumRepository = AlbumDao(jdbc)
    val artistDao: ArtistRepository = ArtistDao(jdbc)
    val coverArtDao: CoverArtRepository = CoverArtDao(jdbc).apply { register() }
    val databaseDao = DatabaseDao(jdbc)
    val mediaFileDao: MediaFileRepository = MediaFileDao(jdbc)
    val musicFolderDao: MusicFolderRepository = MusicFolderDao(jdbc).apply { register() }
    val transcodingDao: TranscodingRepository = TranscodingDao(jdbc).apply { register() }
    val lyricsMetadataDao: LyricsMetadataRepository = LyricsMetadataDao(jdbc.getDataSource())
}
