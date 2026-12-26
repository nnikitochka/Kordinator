package su.nnedition.kord.service

import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.service.scrobbler.LastFMScrobbler
import su.nnedition.kord.service.scrobbler.ListenBrainzScrobbler
import java.time.Instant

/** Отправляет скробблы с использованием учётных данных локальной учётной записи. */
class AudioScrobblerService(private val settings: ScrobblingSettingsService) {
    private var lastFMScrobbler: LastFMScrobbler? = null
    private var listenBrainzScrobbler: ListenBrainzScrobbler? = null

    @Synchronized
    fun register(mediaFile: MediaFile?, userId: Long, submission: Boolean, time: Instant?) {
        if (mediaFile == null || mediaFile.isVideo) return
        val config = settings.load(userId) ?: return
        if (config.lastFmEnabled && config.lastFmUsername != null && config.lastFmPassword != null) {
            val scrobbler = lastFMScrobbler ?: LastFMScrobbler().also { lastFMScrobbler = it }
            scrobbler.register(mediaFile, config.lastFmUsername, config.lastFmPassword, submission, time)
        }
        if (config.listenBrainzEnabled && config.listenBrainzToken != null) {
            val scrobbler = listenBrainzScrobbler ?: ListenBrainzScrobbler().also { listenBrainzScrobbler = it }
            scrobbler.register(mediaFile, config.listenBrainzUrl, config.listenBrainzToken, submission, time)
        }
    }
}
