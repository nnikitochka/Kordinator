package su.nnedition.kord.domain.user

data class SessionAccount(val id: Long, val username: String, val role: String, val libraryIds: Set<Long>)
