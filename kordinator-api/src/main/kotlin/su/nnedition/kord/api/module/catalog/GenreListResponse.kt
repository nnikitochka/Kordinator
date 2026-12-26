package su.nnedition.kord.api.module.catalog

import kotlinx.serialization.Serializable

@Serializable
data class GenreListResponse(val items: List<GenreResponse>, val count: Int)
