package su.nnedition.kord.service.search

import org.apache.lucene.index.DirectoryReader
import org.apache.lucene.index.IndexWriter
import org.apache.lucene.index.IndexWriterConfig
import org.apache.lucene.search.IndexSearcher
import org.apache.lucene.store.ByteBuffersDirectory
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.domain.SearchCriteria
import java.nio.file.Path
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MultiArtistSearchTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun allArtistsAreSearchableWhilePrimaryArtistRemainsSingleSortValue() {
        verifyArtistIndex(listOf("", "  ", "Lead", "Guest with punctuation", "Guest"), "Legacy", "Lead", listOf("lead", "guest"))
        verifyArtistIndex(emptyList(), "Legacy", "Legacy", listOf("legacy"))
        verifyArtistIndex(listOf("", "  "), "Legacy", "Legacy", listOf("legacy"))
    }

    private fun verifyArtistIndex(artists: List<String>, legacyArtist: String, sortValue: String, queries: List<String>) {
        val folder = MusicFolder(1, home.resolve("library"), "Test", MusicFolder.Type.MEDIA, true, Instant.now())
        val track = MediaFile().apply {
            id = 1
            mediaType = MediaFile.MediaType.MUSIC
            title = "Song title"
            artist = legacyArtist
            this.artists = artists
        }
        val analyzers = AnalyzerFactory()
        analyzers.getAnalyzer().use { analyzer ->
            analyzers.getQueryAnalyzer().use {
                ByteBuffersDirectory().use { directory ->
                    IndexWriter(directory, IndexWriterConfig(analyzer)).use { writer ->
                        writer.addDocument(DocumentFactory().createSongDocument(track, folder))
                    }
                    DirectoryReader.open(directory).use { reader ->
                        val searcher = IndexSearcher(reader)
                        val queryFactory = QueryFactory(analyzers)
                        assertEquals(1, reader.numDocs())
                        for (value in queries) {
                            val criteria = SearchCriteria().apply { query = value }
                            assertEquals(1, searcher.count(queryFactory.search(criteria, listOf(folder), IndexType.SONG)), value)
                        }
                        val values = reader.leaves().single().reader().getSortedDocValues(FieldNames.ARTIST)!!
                        assertTrue(values.advanceExact(0))
                        assertEquals(sortValue, values.lookupOrd(values.ordValue()).utf8ToString())
                    }
                }
            }
        }
    }
}
