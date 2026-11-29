package su.nnedition.kord.api.module.auth

import kotlinx.serialization.Serializable

@Serializable
data class PasswordRecoveryAcceptedResponse(
    val message: String = "If an enabled account uses that email, password reset instructions will be sent.",
)
