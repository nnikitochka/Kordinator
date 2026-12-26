package su.nnedition.kord.service

import su.nnedition.kord.domain.PlayStatus
import su.nnedition.kord.domain.Player
import su.nnedition.kord.service.media.MediaFileService
import java.time.Instant
import java.util.UUID

/** Записывает факт удалённого воспроизведения, используя существующие сервисы медиа, текущего воспроизведения и скробблинга. */
class ScrobbleService(
    private val mediaFiles: MediaFileService,
    private val status: StatusService,
    private val scrobbler: AudioScrobblerService,
    val settings: ScrobblingSettingsService,
) {
    fun scrobble(userId: Long, username: String, trackId: Long, time: Instant?, submission: Boolean): Boolean {
        if (trackId !in 0..Int.MAX_VALUE.toLong()) return false
        val mediaFile = mediaFiles.getMediaFile(trackId.toInt()) ?: return false
        val player = Player().apply {
            name = "Kordinator"
            this.username = username
        }
        status.addRemotePlay(PlayStatus(UUID.randomUUID(), mediaFile, player, time ?: Instant.now()))
        mediaFiles.incrementPlayCount(mediaFile)
        scrobbler.register(mediaFile, userId, submission, time)
        return true
    }
}
