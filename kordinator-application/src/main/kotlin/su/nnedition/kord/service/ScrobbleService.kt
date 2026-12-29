package su.nnedition.kord.service

import su.nnedition.kord.service.media.MediaFileService
import java.time.Instant

/** Обновляет счётчик воспроизведений и передаёт событие настроенным сервисам скробблинга. */
class ScrobbleService(
    private val mediaFiles: MediaFileService,
    private val scrobbler: AudioScrobblerService,
    val settings: ScrobblingSettingsService,
) {
    fun scrobble(userId: Long, trackId: Long, time: Instant?, submission: Boolean): Boolean {
        if (trackId !in 0..Int.MAX_VALUE.toLong()) return false
        val mediaFile = mediaFiles.getMediaFile(trackId.toInt()) ?: return false
        mediaFiles.incrementPlayCount(mediaFile)
        scrobbler.register(mediaFile, userId, submission, time)
        return true
    }
}
