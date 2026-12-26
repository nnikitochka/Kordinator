package su.nnedition.kord.audit

fun interface AuditEventRecorder {
    fun record(event: AuditEvent)
}
