package su.nnedition.kord.audit

interface AuditEventStore : AuditEventRecorder {
    fun list(filter: AuditEventFilter): AuditEventPage
}
