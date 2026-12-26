package su.nnedition.kord.api.module.admin.settings

import kotlinx.serialization.Serializable

@Serializable
data class UpdateMusicFolderEntry(
    val id: Int? = null,
    val name: String,
    val path: String,
    val type: String = "MEDIA",
    val enabled: Boolean = true,
    val delete: Boolean = false,
)
