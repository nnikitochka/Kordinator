package su.nnedition.kord.service.lyrics

import org.apache.lucene.index.IndexWriter
import org.slf4j.LoggerFactory
import su.nnedition.kord.domain.lyrics.LyricsFileSignature
import su.nnedition.kord.repository.lyrics.LyricsMetadataRepository
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.service.search.DocumentFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Хранит снимок LRC для каждого полного сканирования и защищает последний зафиксированный индекс текстов песен при ошибках ввода-вывода. */
class LyricsIndexLifecycle(
    private val reader: LyricsFileReader,
    private val documentFactory: DocumentFactory,
    private val metadata: LyricsMetadataRepository?,
) {
    private val rebuilding = AtomicBoolean()
    private val failed = AtomicBoolean()
    private val fingerprints = ConcurrentHashMap<Int, LyricsFileSignature>()

    fun begin(rebuild: Boolean) {
        rebuilding.set(rebuild)
        if (rebuild) {
            failed.set(false)
            fingerprints.clear()
        }
    }

    fun index(mediaFile: MediaFile, folder: MusicFolder, writer: IndexWriter?) {
        if (!rebuilding.get() || !mediaFile.isAudio) return
        try {
            when (val result = reader.read(folder.path, mediaFile.path!!)) {
                is LyricsFileReader.ReadResult.Found -> {
                    val id = mediaFile.id!!
                    writer!!.updateDocument(
                        documentFactory.createPrimarykey(mediaFile),
                        documentFactory.createLyricsDocument(
                            id, folder.id!!, result.document.lines.joinToString(" ") { it.text },
                        ),
                    )
                    fingerprints[id] = LyricsFileSignature(result.document.modifiedAtMillis, result.document.sizeBytes)
                }
                LyricsFileReader.ReadResult.Missing -> Unit
                LyricsFileReader.ReadResult.IoFailure -> error("Failed to read LRC sidecar for ${mediaFile.path}")
            }
        } catch (failure: Exception) {
            failed.set(true)
            LOG.error("Failed to update lyrics index for {}", mediaFile.path, failure)
        }
    }

    fun shouldRollback(successful: Boolean): Boolean = rebuilding.get() && (!successful || failed.get())

    fun persistMetadata(successful: Boolean) {
        if (!rebuilding.get() || !successful || failed.get()) return
        try {
            metadata?.replaceAll(fingerprints)
        } catch (failure: Exception) {
            LOG.error("Failed to persist LRC sidecar metadata", failure)
        }
    }

    fun finish() {
        rebuilding.set(false)
    }

    companion object {
        private val LOG = LoggerFactory.getLogger(LyricsIndexLifecycle::class.java)
    }
}
