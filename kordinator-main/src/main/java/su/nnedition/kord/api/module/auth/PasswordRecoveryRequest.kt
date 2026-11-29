package su.nnedition.kord.api.module.auth

import kotlinx.serialization.Serializable

@Serializable
data class PasswordRecoveryRequest(
    val email: String
)
