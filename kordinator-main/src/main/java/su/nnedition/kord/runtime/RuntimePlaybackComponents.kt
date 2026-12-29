package su.nnedition.kord.runtime

import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.transcoding.TranscodingService
import su.nnedition.kord.repository.playback.TranscodingRepository

/** Граница создания компонентов воспроизведения, принадлежащих одному экземпляру среды выполнения. */
interface RuntimePlaybackComponents {
    fun createTranscodingService(
        transcodingDao: TranscodingRepository,
        settingsService: SettingsService,
        mediaFolderService: MediaFolderService,
    ): TranscodingService
}
