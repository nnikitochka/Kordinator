package su.nnedition.kord.audit

import java.time.Instant

/** A safe, structured description of one meaningful server-side event. */
data class AuditEvent(
    val category: String,
    val action: String,
    val initiatorType: InitiatorType,
    val initiatorId: String? = null,
    val initiatorName: String? = null,
    val targetType: String? = null,
    val targetId: String? = null,
    val targetName: String? = null,
    val result: AuditResult,
    val summary: String? = null,
    val details: Map<String, String> = emptyMap(),
    val operationId: String? = null,
    val occurredAt: Instant = Instant.now(),
)
