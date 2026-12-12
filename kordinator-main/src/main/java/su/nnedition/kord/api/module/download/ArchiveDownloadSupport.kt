package su.nnedition.kord.api.module.download

import com.google.common.util.concurrent.RateLimiter
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respondOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import su.nnedition.kord.service.TransferKind
import su.nnedition.kord.service.UserTransferStatisticsService
import su.nnedition.kord.service.StatusService
import su.nnedition.kord.domain.Player
import su.nnedition.kord.domain.TransferStatus
import su.nnedition.kord.service.library.scan.CatalogTrackFile
import java.io.FilterOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal data class ArchiveFile(val path: Path?, val name: String, val bytes: ByteArray? = null)

internal suspend fun ApplicationCall.respondDownloadFile(
    file: CatalogTrackFile,
    userId: Long,
    username: String,
    statistics: UserTransferStatisticsService?,
    statusService: StatusService?,
    limiter: RateLimiter?,
) {
    val safeName = file.path.fileName.toString().map {
        if (it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "._-") it else '_'
    }.joinToString("").take(150).ifBlank { "download" }
    response.headers.append(HttpHeaders.ContentDisposition, "attachment; filename=\"$safeName\"")
    respondOutputStream(ContentType.parse(file.contentType), contentLength = file.sizeBytes) {
        val status = statusService?.createDownloadStatus(Player().apply { this.username = username; name = "Kordinator" })
        status?.externalFile = file.path
        val counted = ArchiveOutput(this, limiter, status)
        try {
            withContext(Dispatchers.IO) { Files.newInputStream(file.path, LinkOption.NOFOLLOW_LINKS).use { it.copyTo(counted) } }
        } finally {
            if (status != null) statusService.removeDownloadStatus(status)
            if (statistics != null) withContext(NonCancellable + Dispatchers.IO) {
                statistics.record(userId, TransferKind.DOWNLOAD, counted.count)
            }
        }
    }
}

internal suspend fun ApplicationCall.respondArchive(
    filename: String,
    files: List<ArchiveFile>,
    userId: Long,
    username: String,
    statistics: UserTransferStatisticsService?,
    statusService: StatusService?,
    limiter: RateLimiter?,
) {
    val safeName = filename.map { if (it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "._-") it else '_' }.joinToString("")
        .take(120).ifBlank { "download" }
    response.headers.append(HttpHeaders.ContentDisposition, "attachment; filename=\"$safeName.zip\"")
    response.headers.append(HttpHeaders.CacheControl, "private, no-store")
    respondOutputStream(ContentType.Application.Zip) {
        val status = statusService?.createDownloadStatus(Player().apply { this.username = username; name = "Kordinator" })
        val counted = ArchiveOutput(this, limiter, status)
        try {
            withContext(Dispatchers.IO) {
                ZipOutputStream(counted).use { zip ->
                    val names = HashSet<String>()
                    files.forEach { file ->
                        status?.externalFile = file.path
                        var name = file.name
                        var suffix = 2
                        while (!names.add(name)) name = "${file.name} (${suffix++})"
                        zip.putNextEntry(ZipEntry(name))
                        if (file.bytes != null) zip.write(file.bytes)
                        else Files.newInputStream(requireNotNull(file.path), LinkOption.NOFOLLOW_LINKS).use { it.copyTo(zip, 64 * 1024) }
                        zip.closeEntry()
                    }
                }
            }
        } finally {
            if (status != null) statusService.removeDownloadStatus(status)
            if (statistics != null) withContext(NonCancellable + Dispatchers.IO) {
                statistics.record(userId, TransferKind.DOWNLOAD, counted.count)
            }
        }
    }
}

private class ArchiveOutput(output: OutputStream, private val limiter: RateLimiter?, private val status: TransferStatus?) : FilterOutputStream(output) {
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
