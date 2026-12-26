package su.nnedition.kord.api.module.metadata

import kotlinx.serialization.Serializable

@Serializable
internal data class ByteRange(val start: Long, val end: Long)
