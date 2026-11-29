package su.nnedition.kord.api.module.auth

import kotlinx.serialization.Serializable

@Serializable
data class CompletePasswordRecoveryRequest(
    val token: String,
    val newPassword: String,
)
