package su.nnedition.kord.api.module.admin.status

import kotlinx.serialization.Serializable

@Serializable
data class AdminHealthResponse(val status: String, val components: List<HealthComponentResponse>)
