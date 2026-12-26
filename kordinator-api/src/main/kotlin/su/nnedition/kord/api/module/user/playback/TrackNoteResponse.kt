package su.nnedition.kord.api.module.user.playback

import kotlinx.serialization.Serializable

@Serializable
data class TrackNoteResponse(val trackId: Long, val note: String?, val createdAt: String?, val updatedAt: String?)
