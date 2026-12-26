package su.nnedition.kord.api.module.admin.status

import kotlinx.serialization.Serializable

@Serializable
data class TransferSampleResponse(val timestamp: Long, val bytesTransferred: Long)
