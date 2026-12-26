package su.nnedition.kord.dao.listening

internal data class ListeningExistingEvent(
    val sessionId: String,
    val trackId: Long,
    val startMs: Long,
    val endMs: Long,
)
