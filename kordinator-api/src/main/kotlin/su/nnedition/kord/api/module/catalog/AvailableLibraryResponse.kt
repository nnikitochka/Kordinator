package su.nnedition.kord.api.module.catalog

import kotlinx.serialization.Serializable

@Serializable
data class AvailableLibraryResponse(val id: Long, val name: String)
