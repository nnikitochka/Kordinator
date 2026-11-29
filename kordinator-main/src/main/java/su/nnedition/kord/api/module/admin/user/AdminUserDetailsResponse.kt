package su.nnedition.kord.api.module.admin.user

import kotlinx.serialization.Serializable

@Serializable
data class AdminUserDetailsResponse(val user: AdminUserResponse, val libraryIds: List<Long>)
