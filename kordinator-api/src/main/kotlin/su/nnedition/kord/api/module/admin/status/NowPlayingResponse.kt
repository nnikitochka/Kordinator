package su.nnedition.kord.api.module.admin.status

import kotlinx.serialization.Serializable

@Serializable
data class NowPlayingResponse(
    val transferId: String?,
    val playerId: String?,
    val trackId: Long?,
    val username: String?,
    val artist: String?,
    val title: String?,
    val minutesAgo: Long,
)
