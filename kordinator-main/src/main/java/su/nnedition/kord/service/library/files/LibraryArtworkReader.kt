package su.nnedition.kord.service.library.files

import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import javax.imageio.ImageIO
import org.slf4j.LoggerFactory
import su.nnedition.kord.service.library.scan.CatalogArtwork
import su.nnedition.kord.service.library.scan.CatalogTrackFile
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.selectCoverArt
import su.nnedition.kord.service.metadata.JaudiotaggerParser

internal class LibraryArtworkReader(private val mediaFileService: MediaFileService) {
    fun read(track: CatalogTrackFile, relativePath: String): CatalogArtwork? {
        val settings = mediaFileService.settingsService
        val cover = selectCoverArt(
            settings.getCoverArtSource(),
            settings.getCoverArtFileTypesSet(),
            files = {
                try {
                    Files.list(track.path.parent).use { it.toList() }
                } catch (_: IOException) {
                    emptyList()
                }
            },
            tagCandidates = { sequenceOf(track.path) },
            fromFile = ::readCoverFile,
            fromTag = { file ->
                try {
                    JaudiotaggerParser.getArtwork(file)?.binaryData?.let(::validateArtwork)
                } catch (failure: Exception) {
                    LOG.debug("Could not read embedded cover art for {}", relativePath, failure)
                    null
                }
            },
        )
        return cover ?: DEFAULT_COVER_BYTES?.let { CatalogArtwork(it.copyOf(), "image/jpeg") }
    }

    private fun readCoverFile(file: Path): CatalogArtwork? = try {
        if (Files.size(file) > MAX_ARTWORK_BYTES) null else {
            Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS).use { input ->
                validateArtwork(input.readNBytes(MAX_ARTWORK_BYTES.toInt() + 1))
            }
        }
    } catch (_: IOException) {
        null
    }

    private fun validateArtwork(bytes: ByteArray): CatalogArtwork? {
        if (bytes.isEmpty() || bytes.size > MAX_ARTWORK_BYTES) return null
        return imageContentType(bytes)?.let { CatalogArtwork(bytes, it) }
    }

    private fun imageContentType(bytes: ByteArray): String? = try {
        ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { imageInput ->
            val reader = ImageIO.getImageReaders(imageInput).asSequence().firstOrNull() ?: return null
            try {
                when (reader.formatName.lowercase()) {
                    "jpg", "jpeg" -> "image/jpeg"
                    "png" -> "image/png"
                    "gif" -> "image/gif"
                    "bmp" -> "image/bmp"
                    else -> null
                }
            } finally {
                reader.dispose()
            }
        }
    } catch (_: Exception) {
        null
    }

    private companion object {
        val LOG = LoggerFactory.getLogger(LibraryArtworkReader::class.java)
        const val MAX_ARTWORK_BYTES = 20L * 1024 * 1024
        val DEFAULT_COVER_BYTES: ByteArray? by lazy {
            LibraryArtworkReader::class.java
                .getResourceAsStream("/su/nnedition/kord/controller/default_cover.jpg")
                ?.use { it.readBytes() }
                ?.takeIf { it.isNotEmpty() }
        }
    }
}
