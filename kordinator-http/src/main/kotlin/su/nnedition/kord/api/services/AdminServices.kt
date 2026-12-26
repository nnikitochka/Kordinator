package su.nnedition.kord.api.services

import su.nnedition.kord.service.DatabaseService
import su.nnedition.kord.service.GeneralSettingsAdministrationService
import su.nnedition.kord.service.MusicFolderAdministrationService
import su.nnedition.kord.service.PathWatcherService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.TaskSchedulingService

class AdminServices(
    val settings: SettingsService? = null,
    val generalSettings: GeneralSettingsAdministrationService? = null,
    val musicFolders: MusicFolderAdministrationService? = null,
    val database: DatabaseService? = null,
    val pathWatcher: PathWatcherService? = null,
    val scheduler: TaskSchedulingService? = null,
)
