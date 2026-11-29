package su.nnedition.kord.api.module.admin.settings

import kotlinx.serialization.Serializable

import su.nnedition.kord.service.DatabaseService

@Serializable
data class DatabaseOperationsResponse(
    val backup: DatabaseService.OperationStatus?,
    val export: DatabaseService.OperationStatus?,
    val import: DatabaseService.OperationStatus?,
)
