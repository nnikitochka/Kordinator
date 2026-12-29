package su.nnedition.kord.service.transfer

import java.io.InputStream
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import su.nnedition.kord.domain.TransferStatus
import su.nnedition.kord.domain.user.TransferKind
import su.nnedition.kord.io.PipeStreams
import su.nnedition.kord.service.UserTransferStatisticsService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Отслеживает открытые передачи независимо от воспроизведения и накопительной статистики. */
class TransferMonitor {
    private val active = ConcurrentHashMap<TransferStatus, TransferKind>()

    suspend fun send(
        playerId: String,
        kind: TransferKind,
        userId: Long?,
        statistics: UserTransferStatisticsService?,
        write: suspend (TransferStatus) -> Unit,
    ) {
        val status = start(playerId, kind)
        try {
            write(status)
        } finally {
            finish(status)
            if (userId != null && statistics != null) withContext(NonCancellable + Dispatchers.IO) {
                statistics.record(userId, kind, status.bytesTransferred)
            }
        }
    }

    private fun start(playerId: String, kind: TransferKind): TransferStatus =
        TransferStatus(playerId).also { active[it] = kind }

    fun <T> upload(username: String, filename: String, input: InputStream, write: (InputStream) -> T): T {
        val status = TransferStatus(null, username).apply { externalFile = Path.of(filename) }
        active[status] = TransferKind.UPLOAD
        try {
            return PipeStreams.MonitoredInputStream(input, null, { status }, {}, { _, _ -> }).use(write)
        } finally {
            finish(status)
        }
    }

    private fun finish(transfer: TransferStatus) {
        active.remove(transfer)
    }

    fun snapshot(): Map<TransferStatus, TransferKind> = HashMap(active)
}
