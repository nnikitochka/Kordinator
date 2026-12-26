package su.nnedition.kord.security.local

private const val MIN_PASSWORD_LENGTH = 12
private const val MAX_PASSWORD_LENGTH = 1_024
private val USERNAME_PATTERN = Regex("[A-Za-z0-9._-]{3,64}")
private val EMAIL_PATTERN = Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")

internal val ALLOWED_ROLES = setOf("ADMIN", "USER")

internal fun validateUsername(username: String) {
    require(username.matches(USERNAME_PATTERN)) { "Username must be 3–64 letters, digits, dots, underscores or hyphens" }
}

internal fun validatePassword(password: String) {
    require(password.length in MIN_PASSWORD_LENGTH..MAX_PASSWORD_LENGTH) {
        "Password must contain between $MIN_PASSWORD_LENGTH and $MAX_PASSWORD_LENGTH characters"
    }
}

internal fun normalizeEmail(email: String?): String? {
    val normalized = email?.trim()?.lowercase()?.takeIf(String::isNotEmpty) ?: return null
    require(normalized.length <= 320 && EMAIL_PATTERN.matches(normalized)) { "Email address is invalid" }
    return normalized
}
