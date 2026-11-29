package su.nnedition.kord.api.module.admin.status

import kotlinx.serialization.Serializable

@Serializable
data class CacheStatisticsResponse(val name: String, val hits: Double?, val misses: Double?, val puts: Double?, val removals: Double?)
