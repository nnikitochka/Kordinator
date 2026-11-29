package su.nnedition.kord.api.module.user.playback

import kotlinx.serialization.Serializable

@Serializable
data class SetTrackNoteRequest(val note: String)
