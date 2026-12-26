package su.nnedition.kord.api.module.user.profile

import kotlinx.serialization.Serializable

@Serializable
data class AvatarResponse(val width: Int, val height: Int, val sizeBytes: Int)
