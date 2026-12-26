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
import su.nnedition.kord.repository.user.TrackNoteRepository
import su.nnedition.kord.repository.user.UserRatingRepository

/** Привязывает серверные DAO к соответствующим пулам каталога и учётных записей после подготовки обеих схем. */
class ServerPersistence internal constructor(catalog: PersistenceGraph, accounts: KordinatorDatabase) {
    val media = catalog.daos
    val healthIndicator = catalog.healthIndicator
    val database = media.databaseDao.withAccounts(accounts.dataSource)
    val catalogQueries = CatalogQueries(catalog.dataSource, accounts.dataSource)
    val avatarMigration = AvatarMigrationDao(catalog.dataSource, accounts.dataSource)

    val audit = AuditEventDao(accounts.dataSource)
    val auth = LocalAuthDao(accounts.dataSource, audit)
    val userSettings = LocalUserSettingsStore(accounts.dataSource)
    val playlists = UserPlaylistDao(accounts.dataSource)
    val favorites = FavoriteDao(accounts.dataSource)
    val savedQueue = SavedPlayQueueDao(accounts.dataSource)
    val bookmarks = MediaBookmarkDao(accounts.dataSource)
    val notes: TrackNoteRepository = TrackNoteDao(accounts.dataSource)
    val listening = ListeningDao(accounts.dataSource)
    val shares = CatalogShareDao(accounts.dataSource)
    val ratings: UserRatingRepository = UserRatingDao(accounts.dataSource)
    val scrobbling = ScrobblingSettingsDao(accounts.dataSource)
    val scans = LibraryScanDao(accounts.dataSource)
}
