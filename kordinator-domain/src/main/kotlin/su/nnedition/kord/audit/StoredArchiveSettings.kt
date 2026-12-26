package su.nnedition.kord.audit

import java.time.Instant

data class StoredArchiveSettings(
    val path: String,
    val hotDays: Int,
    val lastRunAt: Instant? = null,
    val lastRunResult: String? = null,
    val lastRunMessage: String? = null,
)
