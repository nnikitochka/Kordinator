package su.nnedition.kord.runtime

import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.audit.EventJournalArchiveService
import su.nnedition.kord.dao.audit.SqliteJournalArchive
import su.nnedition.kord.security.LocalAuthService

/** Команда администратора использует ту же базу данных учётных записей без запуска медиасервисов. */
internal class ServerComposition(runtime: RuntimeCompositionRoot) {
    private val persistence = runtime.createServerPersistence()
    private val journal = EventJournalArchiveService(persistence.audit, SqliteJournalArchive, runtime.configuration.kordinatorHome).also {
        runtime.lifecycleRegistry.registerShutdown("event-journal-archive", it)
    }
    val auth = LocalAuthService(persistence.auth)
    val api: ApiContext by lazy { ServerApiFactory(runtime, persistence, auth, journal).create() }
}
