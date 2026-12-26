package su.nnedition.kord.domain.user

data class UserTransferStatistics(val username: String, val streamed: Long, val downloaded: Long, val uploaded: Long)
