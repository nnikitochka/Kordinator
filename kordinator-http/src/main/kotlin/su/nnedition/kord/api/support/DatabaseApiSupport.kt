package su.nnedition.kord.api.support

import su.nnedition.kord.api.module.admin.settings.DatabaseOperationStatusResponse
import su.nnedition.kord.service.DatabaseService

internal fun DatabaseService.OperationStatus.toResponse() = DatabaseOperationStatusResponse(version, running, failed, message)

internal fun DatabaseService.OperationStatus?.toNullableResponse() = this?.toResponse()
