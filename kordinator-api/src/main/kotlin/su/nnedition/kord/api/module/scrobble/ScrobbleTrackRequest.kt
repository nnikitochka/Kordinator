package su.nnedition.kord.api.module.scrobble

import kotlinx.serialization.Serializable

@Serializable
data class ScrobbleTrackRequest(val time: String? = null, val submission: Boolean = true)
