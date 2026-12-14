package su.nnedition.kord.audit

import java.time.Instant

data class AuditEventFilter(
    val before: AuditCursor? = null,
    val from: Instant? = null,
    val to: Instant? = null,
    val category: String? = null,
    val initiatorType: InitiatorType? = null,
    val initiator: String? = null,
    val target: String? = null,
    val result: AuditResult? = null,
    val limit: Int = 50,
)
