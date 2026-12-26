package su.nnedition.kord.service.database

import kotlinx.serialization.Serializable

@Serializable
internal data class BackupArchiveEntry(
    val sourcePath: String,
    val from: String,
    val to: String,
    val backupPath: String,
)
