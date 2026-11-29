package su.nnedition.kord.api.module.user.profile

import kotlinx.serialization.Serializable

@Serializable
data class CurrentUserResponse(val id: Long, val username: String, val role: String)
