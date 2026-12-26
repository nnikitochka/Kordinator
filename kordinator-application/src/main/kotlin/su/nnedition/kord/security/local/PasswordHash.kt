package su.nnedition.kord.security.local

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

internal object PasswordHash {
    private val secureRandom = SecureRandom()
    private const val SALT_BYTES = 16
    private const val HASH_BYTES = 32
    private const val ARGON_VERSION = Argon2Parameters.ARGON2_VERSION_13
    private const val MEMORY_KIB = 65_536
    private const val ITERATIONS = 3
    private const val PARALLELISM = 1

    fun hash(password: String): String {
        val salt = ByteArray(SALT_BYTES).also(secureRandom::nextBytes)
        val hash = argon2(password, salt)
        val encoder = Base64.getUrlEncoder().withoutPadding()
        return "\$argon2id\$v=$ARGON_VERSION\$m=$MEMORY_KIB,t=$ITERATIONS,p=$PARALLELISM\$" +
            encoder.encodeToString(salt) + "\$" + encoder.encodeToString(hash)
    }

    fun verify(password: String, encoded: String): Boolean {
        val parts = encoded.split('$')
        if (parts.size != 6 || parts[0].isNotEmpty() || parts[1] != "argon2id" ||
            parts[2] != "v=$ARGON_VERSION" || parts[3] != "m=$MEMORY_KIB,t=$ITERATIONS,p=$PARALLELISM"
        ) return false
        return try {
            val decoder = Base64.getUrlDecoder()
            MessageDigest.isEqual(argon2(password, decoder.decode(parts[4])), decoder.decode(parts[5]))
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun argon2(password: String, salt: ByteArray): ByteArray {
        val parameters = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(ARGON_VERSION)
            .withMemoryAsKB(MEMORY_KIB)
            .withIterations(ITERATIONS)
            .withParallelism(PARALLELISM)
            .withSalt(salt)
            .build()
        return ByteArray(HASH_BYTES).also { output ->
            Argon2BytesGenerator().apply { init(parameters) }.generateBytes(password.toCharArray(), output)
        }
    }
}
