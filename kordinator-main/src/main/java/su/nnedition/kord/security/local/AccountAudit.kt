package su.nnedition.kord.security.local

import java.sql.Connection
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.audit.AuditEventRecorder

internal class AccountAudit(private val auditEventRecorder: AuditEventRecorder?) {
    fun record(connection: Connection, event: AuditEvent?, userId: Long, username: String?) {
        if (event == null || auditEventRecorder == null) return
        auditEventRecorder.record(
            connection,
            event.copy(
                targetType = event.targetType ?: "user",
                targetId = userId.toString(),
                targetName = username,
            ),
        )
    }
}
