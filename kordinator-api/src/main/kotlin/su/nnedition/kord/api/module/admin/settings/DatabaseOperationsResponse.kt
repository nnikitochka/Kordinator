package su.nnedition.kord.api.module.admin.settings

import kotlinx.serialization.Serializable

@Serializable
data class DatabaseOperationsResponse(
    val backup: DatabaseOperationStatusResponse?,
    val export: DatabaseOperationStatusResponse?,
    val import: DatabaseOperationStatusResponse?,
)
