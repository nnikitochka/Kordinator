package su.nnedition.kord.domain.listening

data class ListeningExistingEvent(
    val sessionId: String,
    val trackId: Long,
    val startMs: Long,
    val endMs: Long,
)
