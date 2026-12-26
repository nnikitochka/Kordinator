package su.nnedition.kord.service.database

import kotlinx.serialization.Serializable

@Serializable
internal data class BackupArchiveManifest(val archives: List<BackupArchiveEntry>)
