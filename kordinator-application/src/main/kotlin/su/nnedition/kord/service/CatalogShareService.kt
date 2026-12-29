package su.nnedition.kord.service

import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import su.nnedition.kord.repository.sharing.CatalogShareRepository
import su.nnedition.kord.domain.sharing.ShareRecord

/** Хранит отзывные публичные ссылки на треки каталога Kordinator с ограниченным сроком действия. */
class CatalogShareService(
    private val shares: CatalogShareRepository,
    private val catalog: MediaCatalogService,
) {
    fun create(
        ownerId: Long,
        trackIds: List<Long>,
        description: String?,
        expiresAt: Instant?,
        accessibleLibraryIds: Set<Long>?,
    ): ShareRecord {
        require(trackIds.isNotEmpty() && trackIds.size <= MAX_TRACKS) { "A share must contain between 1 and $MAX_TRACKS tracks" }
        require(trackIds.all { it >= 0 }) { "Track IDs must be non-negative" }
        require(description == null || description.length <= MAX_DESCRIPTION_LENGTH) { "Description is too long" }
        require(expiresAt == null || expiresAt.isAfter(Instant.now())) { "Expiration must be in the future" }
        require(catalog.tracksByCoreIds(trackIds, accessibleLibraryIds).size == trackIds.size) {
            "Track does not exist or is not accessible"
        }
        val token = newToken()
        return shares.create(ownerId, trackIds, normalize(description), expiresAt, hashToken(token)).copy(token = token)
    }

    fun list(ownerId: Long): List<ShareRecord> = shares.list(ownerId)

    fun get(ownerId: Long, shareId: Long): ShareRecord? = shares.get(ownerId, shareId)

    fun update(ownerId: Long, shareId: Long, description: String?, expiresAt: Instant?): Boolean {
        require(description == null || description.length <= MAX_DESCRIPTION_LENGTH) { "Description is too long" }
        require(expiresAt == null || expiresAt.isAfter(Instant.now())) { "Expiration must be in the future" }
        return shares.update(ownerId, shareId, normalize(description), expiresAt)
    }

    fun delete(ownerId: Long, shareId: Long): Boolean = shares.delete(ownerId, shareId)

    fun active(token: String, trackId: Long? = null): Boolean = shares.active(hashToken(token), trackId)

    fun publicShare(token: String): ShareRecord? = shares.visit(hashToken(token))

    private fun normalize(description: String?) = description?.trim()?.takeIf(String::isNotEmpty)

    private fun newToken(): String = ByteArray(32).also(SECURE_RANDOM::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    private fun hashToken(token: String): String = MessageDigest.getInstance("SHA-256")
        .digest(token.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private companion object {
        const val MAX_TRACKS = 500
        const val MAX_DESCRIPTION_LENGTH = 1024
        val SECURE_RANDOM = SecureRandom()
    }
}
