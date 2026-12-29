package su.nnedition.kord.service.playback

import su.nnedition.kord.domain.user.ClientPlayer

data class PlayerStatus(val player: ClientPlayer, val playback: PlaybackSnapshot)
