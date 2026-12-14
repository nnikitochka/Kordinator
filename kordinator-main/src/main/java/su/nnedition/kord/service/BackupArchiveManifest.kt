package su.nnedition.kord.service

import kotlinx.serialization.Serializable

@Serializable
internal data class BackupArchiveManifest(val archives: List<BackupArchiveEntry>)
