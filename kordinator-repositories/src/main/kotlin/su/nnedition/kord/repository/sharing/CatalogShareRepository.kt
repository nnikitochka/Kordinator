package su.nnedition.kord.repository.sharing

import java.time.Instant
import su.nnedition.kord.domain.sharing.ShareRecord

interface CatalogShareRepository {
    fun create(ownerId: Long, trackIds: List<Long>, description: String?, expiresAt: Instant?, tokenHash: String): ShareRecord
    fun list(ownerId: Long): List<ShareRecord>
    fun get(ownerId: Long, shareId: Long): ShareRecord?
    fun update(ownerId: Long, shareId: Long, description: String?, expiresAt: Instant?): Boolean
    fun delete(ownerId: Long, shareId: Long): Boolean
    fun active(tokenHash: String, trackId: Long?): Boolean
    fun visit(tokenHash: String): ShareRecord?
}
