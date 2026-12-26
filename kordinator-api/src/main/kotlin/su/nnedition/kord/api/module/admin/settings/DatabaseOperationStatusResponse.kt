package su.nnedition.kord.api.module.admin.settings

import kotlinx.serialization.Serializable

@Serializable
data class DatabaseOperationStatusResponse(
    val version: Long,
    val running: Boolean,
    val failed: Boolean,
    val message: String,
)
