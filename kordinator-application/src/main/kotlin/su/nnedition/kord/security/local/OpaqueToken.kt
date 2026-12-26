package su.nnedition.kord.security.local

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

internal object OpaqueToken {
    private val secureRandom = SecureRandom()
    private const val TOKEN_BYTES = 32
    private const val MAX_TOKEN_LENGTH = 128

    fun issue(): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(TOKEN_BYTES).also(secureRandom::nextBytes))

    fun isValid(token: String): Boolean = token.isNotBlank() && token.length <= MAX_TOKEN_LENGTH

    fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}
