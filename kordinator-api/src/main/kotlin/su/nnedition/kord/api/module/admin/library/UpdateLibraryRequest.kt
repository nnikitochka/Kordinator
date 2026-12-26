package su.nnedition.kord.api.module.admin.library

import kotlinx.serialization.Serializable

@Serializable
data class UpdateLibraryRequest(val name: String, val path: String? = null)
