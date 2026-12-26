package su.nnedition.kord.service.search

import su.nnedition.kord.repository.media.AlbumRepository
import su.nnedition.kord.repository.media.ArtistRepository
import su.nnedition.kord.repository.media.MediaFileRepository
import su.nnedition.kord.domain.Album
import su.nnedition.kord.domain.Artist
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MediaLibraryStatistics
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.service.lyrics.LyricsIndexLifecycle
import su.nnedition.kord.service.lyrics.LyricsFileReader
import su.nnedition.kord.repository.lyrics.LyricsMetadataRepository
import su.nnedition.kord.util.Util
import org.apache.lucene.index.DirectoryReader
import org.apache.lucene.index.IndexWriter
import org.apache.lucene.index.IndexWriterConfig
import org.apache.lucene.index.Term
import org.apache.lucene.search.IndexSearcher
import org.apache.lucene.store.FSDirectory
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.EnumMap
import java.util.EnumSet
import java.util.concurrent.ConcurrentHashMap

/** Управляет объектами записи и поиска Lucene и жизненным циклом индекса на диске. */
class IndexManager @JvmOverloads constructor(
    private val analyzerFactory: AnalyzerFactory,
    private val documentFactory: DocumentFactory,
    private val mediaFileDao: MediaFileRepository,
    private val artistDao: ArtistRepository,
    private val albumDao: AlbumRepository,
    home: Path,
    lyricsReader: LyricsFileReader = LyricsFileReader(),
    lyricsMetadataDao: LyricsMetadataRepository? = null,
) {
    private val rootIndexDirectory: Path = home.resolve(INDEX_ROOT_DIR_NAME + INDEX_VERSION)
    private fun indexDirectory(type: IndexType): Path = rootIndexDirectory.resolve(type.name.lowercase())
    private val searchers = IndexSearchers(::indexDirectory)
    private val writers = ConcurrentHashMap<IndexType, IndexWriter>()
    private val lyricsLifecycle = LyricsIndexLifecycle(lyricsReader, documentFactory, lyricsMetadataDao)

    fun index(album: Album) {
        val primaryKey = documentFactory.createPrimarykey(album)
        val document = documentFactory.createAlbumId3Document(album)
        try {
            writers[IndexType.ALBUM_ID3]!!.updateDocument(primaryKey, document)
        } catch (error: Exception) {
            LOG.error("Failed to create search index for {}", album, error)
        }
    }

    fun index(artist: Artist, musicFolder: MusicFolder) {
        val primaryKey = documentFactory.createPrimarykey(artist)
        val document = documentFactory.createArtistId3Document(artist, musicFolder)
        try {
            writers[IndexType.ARTIST_ID3]!!.updateDocument(primaryKey, document)
        } catch (error: Exception) {
            LOG.error("Failed to create search index for {}", artist, error)
        }
    }

    fun index(mediaFile: MediaFile, musicFolder: MusicFolder) {
        val primaryKey = documentFactory.createPrimarykey(mediaFile)
        try {
            lyricsLifecycle.index(mediaFile, musicFolder, writers[IndexType.LYRICS])
            when {
                mediaFile.isFile -> writers[IndexType.SONG]!!.updateDocument(
                    primaryKey,
                    documentFactory.createSongDocument(mediaFile, musicFolder)
                )
                mediaFile.isAlbum -> writers[IndexType.ALBUM]!!.updateDocument(
                    primaryKey,
                    documentFactory.createAlbumDocument(mediaFile, musicFolder)
                )
                else -> writers[IndexType.ARTIST]!!.updateDocument(
                    primaryKey,
                    documentFactory.createArtistDocument(mediaFile, musicFolder)
                )
            }
        } catch (error: Exception) {
            LOG.error("Failed to create search index for {}", mediaFile, error)
        }
    }

    @JvmOverloads
    @Synchronized
    fun startIndexing(rebuildLyrics: Boolean = false) {
        check(writers.isEmpty()) { "Search indexing is already in progress" }
        val opened = EnumMap<IndexType, IndexWriter>(IndexType::class.java)
        try {
            for (type in IndexType.entries) {
                opened[type] = createIndexWriter(type, rebuildLyrics && type == IndexType.LYRICS)
            }
        } catch (failure: Throwable) {
            // Не публикуем неполный набор и не фиксируем незавершённое сканирование.
            for (writer in opened.values) {
                suppressCleanupFailure(failure) {
                    writer.directory.use { writer.rollback() }
                }
            }
            throw failure
        }
        lyricsLifecycle.begin(rebuildLyrics)
        writers.putAll(opened)
    }

    @Throws(IOException::class)
    private fun createIndexWriter(indexType: IndexType, recreate: Boolean = false): IndexWriter {
        val indexDirectory = indexDirectory(indexType)
        val config = IndexWriterConfig(if (indexType == IndexType.LYRICS) analyzerFactory.getLyricsAnalyzer() else analyzerFactory.getAnalyzer())
        if (recreate) config.setOpenMode(IndexWriterConfig.OpenMode.CREATE)
        val directory = FSDirectory.open(indexDirectory)
        return try {
            IndexWriter(directory, config)
        } catch (failure: Throwable) {
            suppressCleanupFailure(failure) { directory.close() }
            throw failure
        }
    }

    private inline fun suppressCleanupFailure(failure: Throwable, cleanup: () -> Unit) {
        try {
            cleanup()
        } catch (cleanupFailure: Throwable) {
            if (cleanupFailure !== failure) failure.addSuppressed(cleanupFailure)
        }
    }

    fun expunge() {
        deleteDocuments(IndexType.ARTIST, mediaFileDao.getArtistExpungeCandidates().map(documentFactory::createPrimarykey), "artist")
        deleteDocuments(IndexType.ALBUM, mediaFileDao.getAlbumExpungeCandidates().map(documentFactory::createPrimarykey), "album")
        val songKeys = mediaFileDao.getSongExpungeCandidates().map(documentFactory::createPrimarykey)
        deleteDocuments(IndexType.SONG, songKeys, "song")
        deleteDocuments(IndexType.LYRICS, songKeys, "lyrics")
        deleteDocuments(IndexType.ARTIST_ID3, artistDao.getExpungeCandidates().map(documentFactory::createPrimarykey), "artistId3")
        deleteDocuments(IndexType.ALBUM_ID3, albumDao.getExpungeCandidates().map(documentFactory::createPrimarykey), "albumId3")
    }

    private fun deleteDocuments(indexType: IndexType, primaryKeys: List<Term>, entityName: String) {
        try {
            writers[indexType]!!.deleteDocuments(*primaryKeys.toTypedArray())
        } catch (error: IOException) {
            LOG.error("Failed to delete {} doc.", entityName, error)
        }
    }

    /** Закрывает все объекты записи и обновляет соответствующие объекты поиска после сканирования. */
    @JvmOverloads
    @Synchronized
    fun stopIndexing(statistics: MediaLibraryStatistics, successful: Boolean = true) {
        EnumSet.allOf(IndexType::class.java).parallelStream().forEach { type ->
            if (type == IndexType.LYRICS && lyricsLifecycle.shouldRollback(successful)) rollbackLyricsIndex()
            else stopIndexing(type, statistics)
        }
        lyricsLifecycle.persistMetadata(successful)
        lyricsLifecycle.finish()
    }

    private fun rollbackLyricsIndex() {
        writers.computeIfPresent(IndexType.LYRICS) { type, writer ->
            try {
                writer.directory.use { writer.rollback() }
                searchers.refresh(type)
            } catch (failure: Exception) {
                LOG.error("Failed to roll back the lyrics index", failure)
            }
            null
        }
    }

    private fun stopIndexing(type: IndexType, statistics: MediaLibraryStatistics) {
        writers.computeIfPresent(type) { mapType, writer ->
            try {
                writer.directory.use {
                    writer.use {
                        val userData = Util.objectToStringMap(statistics)!!
                        it.setLiveCommitData(userData.entries)
                        val updated = -1L != it.commit()
                        LOG.trace("Success to create or update search index : [{}]", mapType)
                        if (updated) searchers.refresh(mapType)
                    }
                }
            } catch (error: IOException) {
                LOG.error("Failed to create search index for {}.", mapType, error)
            }
            null
        }
    }

    /** Возвращает зафиксированную статистику библиотеки только при согласованности всех индексов. */
    fun getStatistics(): MediaLibraryStatistics? {
        val stats = IndexType.entries.parallelStream().map(::readStatistics).toList().toSet()
        if (stats.size > 1) {
            LOG.warn("Differing stats data for different indices: {}", stats.map(Util::objectToStringMap))
        }
        return stats.singleOrNull()
    }

    private fun readStatistics(type: IndexType): MediaLibraryStatistics? = withSearcher(type) { searcher ->
        val reader = searcher.indexReader
        if (reader !is DirectoryReader) {
            LOG.warn("Unexpected index type {} for {}", reader.javaClass, type)
            return@withSearcher null
        }
        try {
            Util.stringMapToValidObject(MediaLibraryStatistics::class.java, reader.indexCommit.userData)
        } catch (error: IOException) {
            LOG.debug("Failed to read index commit data for {}", type, error)
            null
        } catch (error: IllegalArgumentException) {
            LOG.debug("Invalid index commit data for {}", type, error)
            null
        }
    }

    internal fun <T> withSearcher(type: IndexType, action: (IndexSearcher) -> T): T? =
        searchers.withSearcher(type, action)

    fun closeSearchers() = searchers.close()

    fun initializeIndexDirectory() {
        if (Files.isDirectory(rootIndexDirectory)) {
            LOG.info("Index was found (index version {}). ", INDEX_VERSION)
        } else {
            try {
                Files.createDirectories(rootIndexDirectory)
                LOG.info("Index directory was created (index version {}). ", INDEX_VERSION)
            } catch (error: IOException) {
                LOG.warn("Failed to create index directory :  (index version {}). ", INDEX_VERSION, error)
            }
        }
    }

    companion object {
        private val LOG = LoggerFactory.getLogger(IndexManager::class.java)
        // Изменился словарь: индекс 19 нельзя читать новым анализатором.
        private const val INDEX_VERSION = 20
        private const val INDEX_ROOT_DIR_NAME = "index"
    }
}
