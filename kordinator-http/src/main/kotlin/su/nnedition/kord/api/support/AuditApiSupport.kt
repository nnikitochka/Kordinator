package su.nnedition.kord.api.support

import su.nnedition.kord.api.module.admin.audit.AuditEventPageResponse
import su.nnedition.kord.api.module.admin.audit.AuditEventResponse
import su.nnedition.kord.api.module.admin.audit.EventJournalArchiveSettingsResponse
import su.nnedition.kord.api.module.admin.audit.UnavailableArchiveRangeResponse
import su.nnedition.kord.audit.AuditEventPage
import su.nnedition.kord.audit.AuditEventRecord
import su.nnedition.kord.audit.EventJournalArchiveSettings

private fun AuditEventRecord.toResponse() = with(event) {
    AuditEventResponse(this@toResponse.id.toString(), occurredAt.toString(), category, action, initiatorType.name,
        initiatorId, initiatorName, targetType, targetId, targetName, result.name, summary, details, operationId)
}

internal fun AuditEventPage.toResponse() = AuditEventPageResponse(
    events.map { it.toResponse() }, nextCursor,
    unavailableArchives.map { UnavailableArchiveRangeResponse(it.from, it.to) },
)

internal fun EventJournalArchiveSettings.toResponse() = EventJournalArchiveSettingsResponse(
    archivePath, hotDays, defaultArchivePath, lastRunAt, lastRunResult, lastRunMessage, running,
)
