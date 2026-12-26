package su.nnedition.kord.domain.user

data class LocalUserAccount(
    val id: Long,
    val username: String,
    val role: String,
    val enabled: Boolean,
    val email: String? = null,
)
