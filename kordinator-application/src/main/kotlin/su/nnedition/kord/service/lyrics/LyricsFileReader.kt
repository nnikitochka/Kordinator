package su.nnedition.kord.service.lyrics

import su.nnedition.lrclib.Lyric
import su.nnedition.lrclib.LyricParser
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.file.NoSuchFileException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/** Читает единственный одноимённый LRC-файл, сопровождающий медиатрек. */
class LyricsFileReader(private val maxBytes: Long = DEFAULT_MAX_BYTES) {
    fun read(libraryRoot: Path, relativeTrackPath: String): ReadResult {
        val root = try {
            libraryRoot.toRealPath()
        } catch (_: Exception) {
            return ReadResult.IoFailure
        }
        val audio = root.resolve(relativeTrackPath).normalize()
        if (!audio.startsWith(root) || Files.isSymbolicLink(audio)) return ReadResult.Missing

        val sidecar = audio.resolveSibling(audio.fileName.toString().substringBeforeLast('.', audio.fileName.toString()) + ".lrc")
        if (!sidecar.startsWith(root) || Files.isSymbolicLink(sidecar)) return ReadResult.Missing

        return try {
            val realFile = sidecar.toRealPath()
            if (!realFile.startsWith(root) || !Files.isRegularFile(realFile)) return ReadResult.Missing
            val bytes = Files.newInputStream(realFile, LinkOption.NOFOLLOW_LINKS).use {
                it.readNBytes((maxBytes + 1).toInt())
            }
            if (bytes.size > maxBytes) return ReadResult.Missing
            val size = bytes.size.toLong()
            val content = bytes.decodeToString(throwOnInvalidSequence = true)
            val lyric = try {
                Lyric(LyricParser.parse(content.lineSequence().toList()))
            } catch (_: Exception) {
                return ReadResult.Missing
            }
            val lines = lyric.lyric.map { LyricLine(it.timing, it.text) }
            if (lines.none { it.text.isNotBlank() }) return ReadResult.Missing
            ReadResult.Found(
                LyricDocument(
                    lines,
                    lyric.meta.offset,
                    Files.getLastModifiedTime(realFile).toMillis(),
                    size,
                ),
            )
        } catch (_: NoSuchFileException) {
            ReadResult.Missing
        } catch (_: IllegalArgumentException) {
            ReadResult.Missing
        } catch (_: CharacterCodingException) {
            ReadResult.Missing
        } catch (_: IOException) {
            ReadResult.IoFailure
        } catch (_: Exception) {
            ReadResult.IoFailure
        }
    }

    data class LyricLine(val startMs: Long, val text: String)

    data class LyricDocument(
        val lines: List<LyricLine>,
        val offsetMillis: Long?,
        val modifiedAtMillis: Long,
        val sizeBytes: Long,
    )

    sealed interface ReadResult {
        data class Found(val document: LyricDocument) : ReadResult
        data object Missing : ReadResult
        data object IoFailure : ReadResult
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 1_048_576L
    }
}
