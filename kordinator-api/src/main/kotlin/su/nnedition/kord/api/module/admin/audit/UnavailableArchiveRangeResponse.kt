package su.nnedition.kord.api.module.admin.audit

import kotlinx.serialization.Serializable

@Serializable
data class UnavailableArchiveRangeResponse(val from: String, val to: String)
