package su.nnedition.kord.service.playback

import su.nnedition.kord.service.settings.LocalUserSettingsAccountMissingException
import su.nnedition.kord.service.settings.SettingsUserAccess

fun PlayerRegistry.visiblePlayback(settings: SettingsUserAccess): List<PlayingTrack> {
    val visibility = mutableMapOf<Long, Boolean>()
    return userFeed().filter { entry ->
        val userId = entry.player.userId ?: return@filter false
        val username = entry.player.username ?: return@filter false
        visibility.getOrPut(userId) {
            try {
                settings.getUserSettings(userId, username).nowPlayingAllowed
            } catch (_: LocalUserSettingsAccountMissingException) {
                false
            }
        }
    }
}
