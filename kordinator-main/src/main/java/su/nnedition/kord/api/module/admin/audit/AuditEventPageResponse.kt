package su.nnedition.kord.api.module.admin.audit

import kotlinx.serialization.Serializable
import su.nnedition.kord.audit.AuditEventPage
import su.nnedition.kord.audit.UnavailableArchiveRange

@Serializable
data class AuditEventPageResponse(
    val events: List<AuditEventResponse>,
    val nextCursor: String?,
    val unavailableArchives: List<UnavailableArchiveRange> = emptyList(),
) {
    companion object {
        fun from(page: AuditEventPage) = AuditEventPageResponse(page.events.map(AuditEventResponse::from), page.nextCursor, page.unavailableArchives)
    }
}
