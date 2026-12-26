package su.nnedition.kord.dao.audit

import java.sql.Connection
import su.nnedition.kord.audit.AuditEvent

/** Append on the caller's connection. Failures must abort the owning transaction. */
fun interface TransactionalAuditRecorder {
    fun record(connection: Connection, event: AuditEvent)
}
