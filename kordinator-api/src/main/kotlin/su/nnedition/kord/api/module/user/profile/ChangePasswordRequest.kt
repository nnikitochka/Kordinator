package su.nnedition.kord.api.module.user.profile

import kotlinx.serialization.Serializable

@Serializable
data class ChangePasswordRequest(val currentPassword: String, val newPassword: String)
