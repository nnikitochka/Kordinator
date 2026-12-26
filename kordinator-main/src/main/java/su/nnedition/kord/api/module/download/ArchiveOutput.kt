package su.nnedition.kord.api.module.download

import com.google.common.util.concurrent.RateLimiter
import su.nnedition.kord.domain.TransferStatus
import java.io.FilterOutputStream
import java.io.OutputStream

internal class ArchiveOutput(output: OutputStream, private val limiter: RateLimiter?, private val status: TransferStatus?) : FilterOutputStream(output) {
    var count: Long = 0
        private set
    override fun write(value: Int) {
        limiter?.acquire()
        out.write(value)
        count++
        status?.addBytesTransferred(1)
    }
    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        if (length == 0) return
        limiter?.acquire(length)
        out.write(bytes, offset, length)
        count += length
        status?.addBytesTransferred(length.toLong())
    }
}
