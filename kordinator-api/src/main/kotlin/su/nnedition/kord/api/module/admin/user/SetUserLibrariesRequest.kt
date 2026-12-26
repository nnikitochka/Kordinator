package su.nnedition.kord.api.module.admin.user

import kotlinx.serialization.Serializable

@Serializable
data class SetUserLibrariesRequest(val libraryIds: Set<Long>)
