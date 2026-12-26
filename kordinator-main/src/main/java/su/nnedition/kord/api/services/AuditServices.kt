package su.nnedition.kord.api.services

import su.nnedition.kord.audit.AuditEventRecorder
import su.nnedition.kord.audit.AuditEventStore
import su.nnedition.kord.audit.EventJournalArchiveService

class AuditServices(
    val archives: EventJournalArchiveService? = null,
    val recorder: AuditEventRecorder? = archives,
    val store: AuditEventStore? = recorder as? AuditEventStore,
)
