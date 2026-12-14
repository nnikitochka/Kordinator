package su.nnedition.kord.audit

import java.sql.Connection

interface AuditEventRecorder {
    fun record(event: AuditEvent)

    /** Append using the caller's transaction when an operation already owns a JDBC connection. */
    fun record(connection: Connection, event: AuditEvent)
}
