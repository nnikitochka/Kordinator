package su.nnedition.kord.api.module.admin.audit

import kotlinx.serialization.Serializable

@Serializable
data class EventJournalArchiveSettingsResponse(
    val archivePath: String,
    val hotDays: Int,
    val defaultArchivePath: String,
    val lastRunAt: String?,
    val lastRunResult: String?,
    val lastRunMessage: String?,
    val running: Boolean,
)
