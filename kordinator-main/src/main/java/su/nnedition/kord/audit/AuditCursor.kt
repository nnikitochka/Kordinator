package su.nnedition.kord.audit

import java.time.Instant

data class AuditCursor(val occurredAt: Instant, val id: Long)
