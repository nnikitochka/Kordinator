package su.nnedition.kord.api.module.rating

import kotlinx.serialization.Serializable

@Serializable
data class SetTrackRatingRequest(val rating: Int)
