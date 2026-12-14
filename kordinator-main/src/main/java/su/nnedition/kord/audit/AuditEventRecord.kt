package su.nnedition.kord.audit

import java.time.Instant

data class AuditEventRecord(
    val id: Long,
    val event: AuditEvent,
)
