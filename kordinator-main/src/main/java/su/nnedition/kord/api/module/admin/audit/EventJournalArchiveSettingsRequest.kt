package su.nnedition.kord.api.module.admin.audit

import kotlinx.serialization.Serializable

@Serializable
data class EventJournalArchiveSettingsRequest(val archivePath: String = "", val hotDays: Int = 90)
