package su.nnedition.kord.api.module.admin.user

import kotlinx.serialization.Serializable

@Serializable
data class CreateUserRequest(val username: String, val password: String, val role: String = "USER", val email: String? = null)
