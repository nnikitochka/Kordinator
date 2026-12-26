package su.nnedition.kord.service.search

import org.apache.lucene.analysis.standard.StandardAnalyzer
import org.apache.lucene.document.Document
import org.apache.lucene.document.Field
import org.apache.lucene.document.TextField
import org.apache.lucene.index.DirectoryReader
import org.apache.lucene.index.IndexWriter
import org.apache.lucene.index.IndexWriterConfig
import org.apache.lucene.store.AlreadyClosedException
import org.apache.lucene.store.FSDirectory
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when` as whenever
import su.nnedition.kord.dao.AlbumDao
import su.nnedition.kord.dao.ArtistDao
import su.nnedition.kord.dao.MediaFileDao
import su.nnedition.kord.repository.lyrics.LyricsMetadataRepository
import su.nnedition.kord.domain.Album
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.RandomSearchCriteria
import su.nnedition.kord.domain.SearchCriteria
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.domain.MediaLibraryStatistics
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.runtime.RuntimeCompositionRoot
import su.nnedition.kord.runtime.RuntimeConfiguration
import su.nnedition.kord.runtime.RuntimeSearchServiceFactory
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.sql.DataSource
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IndexCompatibilityTest {
    @TempDir
    lateinit var home: Path

    private val managers = mutableListOf<IndexManager>()

    @AfterEach
    fun closeReaders() = managers.forEach { it.closeSearchers() }

    @Test
    fun runtimeShutdownWaitsForSearchAndClosesReadersAndDirectoriesOnce() {
        val runtime = RuntimeCompositionRoot(RuntimeConfiguration(mapOf("kordinator.home" to home.toString())))
        val lifecycle = runtime.lifecycleRegistry
        val executor = Executors.newSingleThreadExecutor()
        try {
            runtime.createPersistenceGraph(mock(DataSource::class.java))
            val manager = runtime.createIndexManager()
            assertTrue(manager === runtime.createIndexManager())
            assertEquals(1, lifecycle.getShutdownItems().count { it.name() == "indexSearchers" })
            commitTrack(manager, home)
            val readers = IndexType.entries.map { type ->
                requireNotNull(manager.withSearcher(type) { searcher ->
                    val reader = searcher.indexReader as DirectoryReader
                    reader to reader.directory()
                })
            }
            val started = CountDownLatch(1)
            val shutdown = requireNotNull(manager.withSearcher(IndexType.SONG) { searcher ->
                val future = executor.submit {
                    started.countDown()
                    lifecycle.shutdown()
                }
                assertTrue(started.await(5, TimeUnit.SECONDS))
                assertFailsWith<TimeoutException> { future.get(100, TimeUnit.MILLISECONDS) }
                assertEquals(1, searcher.indexReader.numDocs())
                future
            })
            shutdown.get(5, TimeUnit.SECONDS)
            manager.closeSearchers()
            readers.forEach { (reader, directory) ->
                assertEquals(0, reader.refCount)
                assertFailsWith<AlreadyClosedException> { directory.listAll() }
            }
            assertNull(manager.withSearcher(IndexType.SONG) { it.indexReader })
        } finally {
            executor.shutdownNow()
            lifecycle.shutdown()
        }
    }

    @Test
    fun newVersionAndSeparateHomesNeverReadOrRemoveOldIndex() {
        val first = Files.createDirectory(home.resolve("first"))
        val second = Files.createDirectory(home.resolve("second"))
        val legacy = first.resolve("index19/song")
        Files.createDirectories(legacy)
        FSDirectory.open(legacy).use { directory ->
            StandardAnalyzer().use { analyzer ->
                IndexWriter(directory, IndexWriterConfig(analyzer)).use { writer ->
                    writer.addDocument(Document().apply { add(TextField(FieldNames.TITLE, "legacy", Field.Store.NO)) })
                }
            }
        }
        val legacyFiles = Files.list(legacy).use { entries -> entries.toList().associateWith(Files::readAllBytes) }
        val firstRuntime = RuntimeCompositionRoot(RuntimeConfiguration(mapOf("kordinator.home" to first.toString())))
        val secondRuntime = RuntimeCompositionRoot(RuntimeConfiguration(mapOf("kordinator.home" to second.toString())))
        val firstSource = mock(DataSource::class.java)
        val secondSource = mock(DataSource::class.java)
        val unrelated = home.resolve("unrelated")
        val oldHome = System.setProperty("kordinator.home", unrelated.toString())
        try {
            firstRuntime.createPersistenceGraph(firstSource)
            secondRuntime.createPersistenceGraph(secondSource)
            val firstManager = firstRuntime.createIndexManager()
            val secondManager = secondRuntime.createIndexManager()
            firstManager.initializeIndexDirectory()
            assertNull(firstManager.withSearcher(IndexType.SONG) { it.indexReader })
            assertFalse(Files.exists(second.resolve("index20")))
            secondManager.initializeIndexDirectory()
            assertNull(secondManager.withSearcher(IndexType.SONG) { it.indexReader })
            commitTrack(firstManager, first)
            assertFalse(Files.exists(second.resolve("index20/song")))
            assertEquals(1, songCommit(first).first)
            commitTrack(secondManager, second)
            assertEquals(1, songCommit(second).first)
            assertEquals(legacyFiles.keys, Files.list(legacy).use { it.toList().toSet() })
            legacyFiles.forEach { (path, bytes) -> assertTrue(bytes.contentEquals(Files.readAllBytes(path)), path.toString()) }
            assertFalse(Files.exists(unrelated))
            verifyNoInteractions(firstSource, secondSource)
        } finally {
            try {
                try {
                    firstRuntime.lifecycleRegistry.shutdown()
                } finally {
                    secondRuntime.lifecycleRegistry.shutdown()
                }
            } finally {
                if (oldHome == null) System.clearProperty("kordinator.home")
                else System.setProperty("kordinator.home", oldHome)
            }
        }
    }

    @Test
    fun readingStatisticsDoesNotPinAnyIndexReader() {
        val manager = manager(home)
        commitTrack(manager, home)
        val readers = IndexType.entries.associateWith { type ->
            requireNotNull(manager.withSearcher(type) { it.indexReader })
        }
        repeat(3) { assertEquals(1, manager.getStatistics()?.getSongCount()) }
        readers.forEach { (type, reader) -> assertEquals(1, reader.refCount, type.name) }
        assertFailsWith<IllegalStateException> {
            manager.withSearcher<Unit>(IndexType.SONG) { error("Query failed") }
        }
        assertEquals(1, readers.getValue(IndexType.SONG).refCount)

        manager.withSearcher(IndexType.SONG) { previous ->
            manager.startIndexing()
            manager.index(track(2), folder(home))
            manager.stopIndexing(MediaLibraryStatistics().apply { setSongCount(2) })
            assertEquals(1, previous.indexReader.numDocs())
            assertEquals(2, manager.withSearcher(IndexType.SONG) { it.indexReader.numDocs() })
        }
        assertEquals(0, readers.getValue(IndexType.SONG).refCount)
        assertEquals(2, manager.getStatistics()?.getSongCount())
    }

    @Test
    fun catalogQueriesKeepFolderFiltersAndReleaseSearchers() {
        val manager = manager(home)
        val library = folder(home)
        val folders = listOf(library)
        val song = track(1)
        val directory = track(2).apply {
            mediaType = MediaFile.MediaType.ALBUM
            albumName = "Test album"
        }
        val album = Album().apply {
            id = 3
            folderId = library.id
            name = "Test album"
            artist = "A band"
        }
        manager.startIndexing()
        manager.index(song, library)
        manager.index(directory, library)
        manager.index(album)
        manager.stopIndexing(MediaLibraryStatistics())

        val files = mock(MediaFileService::class.java)
        val albums = mock(AlbumDao::class.java)
        whenever(files.getMediaFile(1)).thenReturn(song)
        whenever(files.getMediaFile(2)).thenReturn(directory)
        whenever(albums.getAlbum(3)).thenReturn(album)
        val search = SearchServiceImpl(
            QueryFactory(AnalyzerFactory()), manager, SearchServiceUtilities(mock(ArtistDao::class.java), albums, files),
        )
        val criteria = SearchCriteria().apply {
            query = "track"
            count = 10
        }
        assertEquals(listOf(song), search.search(criteria, folders, IndexType.SONG).mediaFiles)
        assertEquals(listOf(song), search.getRandomSongs(RandomSearchCriteria(1, null, null, null, folders)))
        assertEquals(listOf(directory), search.getRandomAlbums(1, folders))
        assertEquals(listOf(album), search.getRandomAlbumsId3(1, folders))
        assertTrue(search.getRandomAlbums(1, emptyList()).isEmpty())
        assertTrue(search.getRandomAlbumsId3(1, emptyList()).isEmpty())
        for (type in listOf(IndexType.SONG, IndexType.ALBUM, IndexType.ALBUM_ID3)) {
            assertEquals(2, manager.withSearcher(type) { it.indexReader.refCount }, type.name)
        }
    }

    @Test
    fun invalidCommitDataDoesNotPinTheReaderOrReturnPartialStatistics() {
        val manager = manager(home)
        commitTrack(manager, home)
        FSDirectory.open(home.resolve("index20/song")).use { directory ->
            StandardAnalyzer().use { analyzer ->
                IndexWriter(directory, IndexWriterConfig(analyzer)).use { writer ->
                    writer.setLiveCommitData(mapOf("songCount" to "invalid").entries)
                }
            }
        }
        repeat(2) { assertNull(manager.getStatistics()) }
        val reader = requireNotNull(manager.withSearcher(IndexType.SONG) { it.indexReader })
        assertEquals(1, reader.refCount)
    }

    @Test
    fun failedStartReleasesAllAcquiredWritersWithoutChangingLastCommit() {
        val metadata = mock(LyricsMetadataRepository::class.java)
        val manager = manager(home, metadata)
        manager.initializeIndexDirectory()
        commitTrack(manager, home)
        val previous = songCommit(home)
        val blocked = home.resolve("index20/album")
        val saved = home.resolve("saved-album")
        Files.move(blocked, saved)
        Files.writeString(blocked, "not a directory")
        assertFailsWith<IOException> { manager.startIndexing(rebuildLyrics = true) }
        assertEquals(previous, songCommit(home))
        verifyNoInteractions(metadata)
        Files.delete(blocked)
        Files.move(saved, blocked)

        // Повторная попытка обязана получить все блокировки, включая ранее открытый song.
        manager.startIndexing()
        assertFailsWith<IllegalStateException> { manager.startIndexing() }
        manager.index(track(2), folder(home))
        manager.stopIndexing(MediaLibraryStatistics().apply { setSongCount(2) })
        assertEquals(2, songCommit(home).first)
    }

    private fun manager(path: Path, metadata: LyricsMetadataRepository? = null): IndexManager =
        RuntimeSearchServiceFactory.createIndexManager(
            AnalyzerFactory(), DocumentFactory(), mock(MediaFileDao::class.java),
            mock(ArtistDao::class.java), mock(AlbumDao::class.java), path, metadata,
        ).also(managers::add)

    private fun track(trackId: Int): MediaFile = MediaFile().apply {
        id = trackId
        mediaType = MediaFile.MediaType.MUSIC
        title = "The track $trackId"
        artist = "A band"
    }

    private fun folder(path: Path) = MusicFolder(1, path.resolve("library"), "Test", MusicFolder.Type.MEDIA, true, Instant.now())

    private fun commitTrack(manager: IndexManager, path: Path) {
        manager.startIndexing()
        manager.index(track(1), folder(path))
        manager.stopIndexing(MediaLibraryStatistics().apply { setSongCount(1) })
    }

    private fun songCommit(path: Path): Pair<Int, Map<String, String>> = FSDirectory.open(path.resolve("index20/song")).use { directory ->
        DirectoryReader.open(directory).use { reader -> reader.numDocs() to reader.indexCommit.userData.toMap() }
    }
}
