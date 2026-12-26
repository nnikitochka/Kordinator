package su.nnedition.kord.api.module.catalog

import kotlinx.serialization.Serializable

@Serializable
data class GenreResponse(val name: String, val trackCount: Int, val albumCount: Int)
