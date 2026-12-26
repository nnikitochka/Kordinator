package su.nnedition.kord.api.module.admin.library

import kotlinx.serialization.Serializable

@Serializable
data class CreateLibraryRequest(val name: String, val path: String)
