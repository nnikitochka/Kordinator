package su.nnedition.kord.api.module.library

import kotlinx.serialization.Serializable

@Serializable
data class KordinatorLibraryFolder(
    val id: Int,
    val name: String,
)
