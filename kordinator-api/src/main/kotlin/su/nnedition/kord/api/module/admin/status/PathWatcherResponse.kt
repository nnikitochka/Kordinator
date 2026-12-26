package su.nnedition.kord.api.module.admin.status

import kotlinx.serialization.Serializable

@Serializable
data class PathWatcherResponse(val name: String, val path: String)
