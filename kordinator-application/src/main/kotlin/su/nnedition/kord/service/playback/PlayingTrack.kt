package su.nnedition.kord.service.playback

import su.nnedition.kord.domain.user.ClientPlayer

data class PlayingTrack(val player: ClientPlayer, val trackId: Long, val minutesAgo: Long)
