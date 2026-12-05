package su.nnedition.kord.runtime

import su.nnedition.kord.dao.*

data class DaoGraph(
    val albumDao: AlbumDao,
    val artistDao: ArtistDao,
    val avatarDao: AvatarDao,
    val coverArtDao: CoverArtDao,
    val databaseDao: DatabaseDao,
    val mediaFileDao: MediaFileDao,
    val musicFolderDao: MusicFolderDao,
    val playQueueDao: PlayQueueDao,
    val playlistDao: PlaylistDao,
    val ratingDao: RatingDao,
    val shareDao: ShareDao,
    val transcodingDao: TranscodingDao,
    val userDao: UserDao,
)

/** Builds the DAO layer on a shared JDBC helper. */
class DaoFactory {
    fun create(jdbcHelper: JdbcHelper): DaoGraph {
        return DaoGraph(
            albumDao = AlbumDao(jdbcHelper),
            artistDao = ArtistDao(jdbcHelper),
            avatarDao = AvatarDao(jdbcHelper),
            coverArtDao = CoverArtDao(jdbcHelper).apply { register() },
            databaseDao = DatabaseDao(jdbcHelper),
            mediaFileDao = MediaFileDao(jdbcHelper),
            musicFolderDao = MusicFolderDao(jdbcHelper).apply { register() },
            playQueueDao = PlayQueueDao(jdbcHelper).apply { register() },
            playlistDao = PlaylistDao(jdbcHelper).apply { register() },
            ratingDao = RatingDao(jdbcHelper),
            shareDao = ShareDao(jdbcHelper).apply { register() },
            transcodingDao = TranscodingDao(jdbcHelper).apply { register() },
            userDao = UserDao(jdbcHelper),
        )
    }
}
