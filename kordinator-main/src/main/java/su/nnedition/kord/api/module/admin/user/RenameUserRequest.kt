package su.nnedition.kord.api.module.admin.user

import kotlinx.serialization.Serializable

@Serializable
data class RenameUserRequest(val username: String)
