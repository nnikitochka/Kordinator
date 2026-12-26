package su.nnedition.kord.domain.user

data class LoginAccount(val id: Long, val passwordHash: String, val enabled: Boolean)
