package su.nnedition.kord.runtime

import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.transcoding.TranscodingService
import su.nnedition.kord.repository.playback.TranscodingRepository

/** Лениво собирает компоненты воспроизведения под общей блокировкой среды выполнения. */
internal class RuntimePlaybackComposition(private val context: RuntimeCompositionContext) : RuntimePlaybackComponents {
    private var engine: TranscodingService? = null

    override fun createTranscodingService(
        transcodingDao: TranscodingRepository,
        settingsService: SettingsService,
        mediaFolderService: MediaFolderService,
    ): TranscodingService = synchronized(context.lock) {
        engine ?: TranscodingService(transcodingDao, settingsService, mediaFolderService, context.transcodingTools)
            .also { engine = it }
    }
}
