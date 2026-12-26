package su.nnedition.kord.service.search

import org.apache.lucene.analysis.standard.StandardAnalyzer
import org.apache.lucene.document.Document
import org.apache.lucene.document.Field
import org.apache.lucene.document.TextField
import org.apache.lucene.index.DirectoryReader
import org.apache.lucene.index.IndexWriter
import org.apache.lucene.index.IndexWriterConfig
import org.apache.lucene.store.FSDirectory
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import su.nnedition.kord.dao.AlbumDao
import su.nnedition.kord.dao.ArtistDao
import su.nnedition.kord.dao.MediaFileDao
import su.nnedition.kord.repository.lyrics.LyricsMetadataRepository
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MediaLibraryStatistics
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.runtime.RuntimeCompositionRoot
import su.nnedition.kord.runtime.RuntimeConfiguration
import su.nnedition.kord.runtime.RuntimeSearchServiceFactory
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import javax.sql.DataSource
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IndexCompatibilityTest {
    @TempDir
    lateinit var home: Path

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
            assertNull(firstManager.getSearcher(IndexType.SONG))
            assertFalse(Files.exists(second.resolve("index20")))
            secondManager.initializeIndexDirectory()
            assertNull(secondManager.getSearcher(IndexType.SONG))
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
        )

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
