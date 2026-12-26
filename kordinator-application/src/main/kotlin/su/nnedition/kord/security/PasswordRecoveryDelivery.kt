package su.nnedition.kord.security

data class PasswordRecoveryDelivery(val username: String, val email: String, val token: String)
