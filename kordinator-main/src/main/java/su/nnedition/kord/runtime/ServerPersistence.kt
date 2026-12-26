package su.nnedition.kord.runtime

import su.nnedition.kord.dao.audit.AuditEventDao
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.dao.bookmark.MediaBookmarkDao
import su.nnedition.kord.dao.catalog.CatalogQueries
import su.nnedition.kord.dao.library.LibraryScanDao
import su.nnedition.kord.dao.listening.ListeningDao
import su.nnedition.kord.dao.playback.SavedPlayQueueDao
import su.nnedition.kord.dao.playlist.UserPlaylistDao
import su.nnedition.kord.dao.settings.LocalUserSettingsStore
import su.nnedition.kord.dao.settings.ScrobblingSettingsDao
import su.nnedition.kord.dao.sharing.CatalogShareDao
import su.nnedition.kord.dao.user.AvatarMigrationDao
import su.nnedition.kord.dao.user.FavoriteDao
import su.nnedition.kord.dao.user.TrackNoteDao
import su.nnedition.kord.dao.user.UserRatingDao
import su.nnedition.kord.repository.audit.JournalRepository
import su.nnedition.kord.repository.auth.LocalAuthRepository
import su.nnedition.kord.repository.bookmark.MediaBookmarkRepository
import su.nnedition.kord.repository.database.DatabaseRepository
import su.nnedition.kord.repository.library.LibraryScanRepository
import su.nnedition.kord.repository.playback.SavedPlayQueueRepository
import su.nnedition.kord.repository.user.FavoriteRepository
import su.nnedition.kord.repository.user.TrackNoteRepository
import su.nnedition.kord.repository.user.UserRatingRepository
import su.nnedition.kord.repository.catalog.CatalogRepository
import su.nnedition.kord.repository.user.AvatarMigrationRepository
import su.nnedition.kord.repository.settings.LocalUserSettingsRepository
import su.nnedition.kord.repository.playlist.UserPlaylistRepository
import su.nnedition.kord.repository.listening.ListeningRepository
import su.nnedition.kord.repository.sharing.CatalogShareRepository
import su.nnedition.kord.repository.settings.ScrobblingSettingsRepository

/** Привязывает серверные DAO к соответствующим пулам каталога и учётных записей после подготовки обеих схем. */
class ServerPersistence internal constructor(catalog: PersistenceGraph, accounts: KordinatorDatabase) {
    val media = catalog.daos
    val healthIndicator = catalog.healthIndicator
    val database: DatabaseRepository = media.databaseDao.withAccounts(accounts.dataSource)
    val catalogQueries: CatalogRepository = CatalogQueries(catalog.dataSource, accounts.dataSource)
    val avatarMigration: AvatarMigrationRepository = AvatarMigrationDao(catalog.dataSource, accounts.dataSource)

    private val auditStorage = AuditEventDao(accounts.dataSource)
    val audit: JournalRepository = auditStorage
    val auth: LocalAuthRepository = LocalAuthDao(accounts.dataSource, auditStorage)
    val userSettings: LocalUserSettingsRepository = LocalUserSettingsStore(accounts.dataSource)
    val playlists: UserPlaylistRepository = UserPlaylistDao(accounts.dataSource)
    val favorites: FavoriteRepository = FavoriteDao(accounts.dataSource)
    val savedQueue: SavedPlayQueueRepository = SavedPlayQueueDao(accounts.dataSource)
    val bookmarks: MediaBookmarkRepository = MediaBookmarkDao(accounts.dataSource)
    val notes: TrackNoteRepository = TrackNoteDao(accounts.dataSource)
    val listening: ListeningRepository = ListeningDao(accounts.dataSource)
    val shares: CatalogShareRepository = CatalogShareDao(accounts.dataSource)
    val ratings: UserRatingRepository = UserRatingDao(accounts.dataSource)
    val scrobbling: ScrobblingSettingsRepository = ScrobblingSettingsDao(accounts.dataSource)
    val scans: LibraryScanRepository = LibraryScanDao(accounts.dataSource)
}
