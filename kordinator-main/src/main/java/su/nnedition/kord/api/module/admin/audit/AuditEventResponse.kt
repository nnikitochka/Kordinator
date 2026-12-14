package su.nnedition.kord.api.module.admin.audit

import kotlinx.serialization.Serializable
import su.nnedition.kord.audit.AuditEventRecord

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
) {
    companion object {
        fun from(record: AuditEventRecord) = with(record.event) {
            AuditEventResponse(record.id.toString(), occurredAt.toString(), category, action, initiatorType.name,
                initiatorId, initiatorName, targetType, targetId, targetName, result.name, summary, details, operationId)
        }
    }
}
