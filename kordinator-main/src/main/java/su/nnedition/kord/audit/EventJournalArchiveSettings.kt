package su.nnedition.kord.audit

import kotlinx.serialization.Serializable

@Serializable
data class EventJournalArchiveSettings(
    val archivePath: String,
    val hotDays: Int,
    val defaultArchivePath: String,
    val lastRunAt: String?,
    val lastRunResult: String?,
    val lastRunMessage: String?,
    val running: Boolean,
)
