package su.nnedition.kord.audit

import kotlinx.serialization.Serializable

@Serializable
data class UnavailableArchiveRange(
    val from: String,
    val to: String,
)
