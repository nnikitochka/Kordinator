package su.nnedition.kord.api.module.admin.audit

import kotlinx.serialization.Serializable

@Serializable
data class AuditEventResponse(
    val id: String,
    val occurredAt: String,
    val category: String,
    val action: String,
    val initiatorType: String,
    val initiatorId: String?,
    val initiatorName: String?,
    val targetType: String?,
    val targetId: String?,
    val targetName: String?,
    val result: String,
    val summary: String?,
    val details: Map<String, String>,
    val operationId: String?,
)
