package su.nnedition.kord.service.search

import org.apache.lucene.analysis.Analyzer
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute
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

/** Проверяет актуальную политику анализатора вместо исключённых исторических тестов стоп-слов. */
class SearchAnalyzerPolicyTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun allWordsAndNormalizationAgreeForIndexAndQuery() {
        val factory = AnalyzerFactory()
        factory.getAnalyzer().use { index ->
            factory.getQueryAnalyzer().use { query ->
                for (field in listOf(FieldNames.TITLE, FieldNames.ALBUM, FieldNames.ARTIST)) {
                    val original = "The a an and of in feat with _Café_ ＡＢＣ John's"
                    val expected = listOf("the", "a", "an", "and", "of", "in", "feat", "with", "cafe", "abc", "john")
                    assertEquals(expected, terms(index, field, original))
                    assertEquals(expected, terms(query, field, original))
                }
                assertEquals(listOf("Rock"), terms(query, FieldNames.GENRE, "(Rock)"))
            }
        }
        factory.getLyricsAnalyzer().use { lyrics ->
            assertEquals(listOf("the", "and", "café"), terms(lyrics, FieldNames.LYRICS, "The and café"))
        }
    }

    @Test
    fun actualSearchFindsCommonWordsAndPrefixesInTitlesAndArtists() {
        val folder = MusicFolder(1, home.resolve("library"), "Test", MusicFolder.Type.MEDIA, true, Instant.now())
        val track = MediaFile().apply {
            id = 1
            mediaType = MediaFile.MediaType.MUSIC
            title = "Theater"
            artist = "A and The Café"
        }
        val analyzerFactory = AnalyzerFactory()
        analyzerFactory.getAnalyzer().use { indexAnalyzer ->
            analyzerFactory.getQueryAnalyzer().use {
                ByteBuffersDirectory().use { directory ->
                    IndexWriter(directory, IndexWriterConfig(indexAnalyzer)).use { writer ->
                        writer.addDocument(DocumentFactory().createSongDocument(track, folder))
                    }
                    DirectoryReader.open(directory).use { reader ->
                        val searcher = IndexSearcher(reader)
                        val queryFactory = QueryFactory(analyzerFactory)
                        for (query in listOf("the", "thea", "and", "a", "cafe", "CAFÉ")) {
                            val criteria = SearchCriteria().apply { this.query = query; count = 10 }
                            assertEquals(1, searcher.count(queryFactory.search(criteria, listOf(folder), IndexType.SONG)), query)
                        }
                        val absent = SearchCriteria().apply { query = "unrelated" }
                        assertEquals(0, searcher.count(queryFactory.search(absent, listOf(folder), IndexType.SONG)))
                    }
                }
            }
        }
    }

    private fun terms(analyzer: Analyzer, field: String, text: String): List<String> =
        analyzer.tokenStream(field, text).use { tokens ->
            val term = tokens.addAttribute(CharTermAttribute::class.java)
            buildList {
                tokens.reset()
                while (tokens.incrementToken()) add(term.toString())
                tokens.end()
            }
        }
}
