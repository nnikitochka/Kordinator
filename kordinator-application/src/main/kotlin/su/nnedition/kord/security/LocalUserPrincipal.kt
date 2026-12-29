package su.nnedition.kord.security

data class LocalUserPrincipal(
    val id: Long,
    val username: String,
    val role: String,
    val allowedLibraryIds: Set<Long> = emptySet(),
) {
    var sessionHash: String = ""
        internal set

    val isAdmin: Boolean get() = role == "ADMIN"
}
