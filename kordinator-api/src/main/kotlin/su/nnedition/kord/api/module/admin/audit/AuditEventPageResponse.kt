package su.nnedition.kord.api.module.admin.audit

import kotlinx.serialization.Serializable

@Serializable
data class AuditEventPageResponse(
    val events: List<AuditEventResponse>,
    val nextCursor: String?,
    val unavailableArchives: List<UnavailableArchiveRangeResponse> = emptyList(),
)
