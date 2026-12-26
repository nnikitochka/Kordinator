package su.nnedition.kord.service.lyrics

import org.apache.lucene.document.IntPoint
import org.apache.lucene.index.Term
import org.apache.lucene.search.BooleanClause.Occur
import org.apache.lucene.search.BooleanQuery
import org.apache.lucene.search.IndexSearcher
import org.apache.lucene.search.ScoreDoc
import org.apache.lucene.search.TermQuery
import org.apache.lucene.search.Query
import su.nnedition.kord.service.search.AnalyzerFactory
import su.nnedition.kord.service.search.FieldNames
import su.nnedition.kord.service.search.IndexManager
import su.nnedition.kord.service.search.IndexType
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute

/** Ищет только по несохраняемому текстовому полю LRC и постранично получает результаты Lucene ограниченными пакетами. */
class LyricsSearchService(
    private val analyzerFactory: AnalyzerFactory,
    private val indexManager: IndexManager,
) {
    fun search(query: String, offset: Int, limit: Int, accessibleLibraries: Set<Long>?): Result {
        if (accessibleLibraries != null && accessibleLibraries.isEmpty()) return Result(0, emptyList())
        val terms = analyzerFactory.getLyricsAnalyzer().tokenStream(FieldNames.LYRICS, query).use { stream ->
            stream.reset()
            val attribute = stream.addAttribute(CharTermAttribute::class.java)
            buildList {
                while (stream.incrementToken()) add(attribute.toString())
                stream.end()
            }
        }.distinct()
        if (terms.isEmpty()) return Result(0, emptyList())

        val builder = BooleanQuery.Builder()
        terms.forEach { builder.add(TermQuery(Term(FieldNames.LYRICS, it)), Occur.MUST) }
        if (accessibleLibraries != null) {
            val ids = accessibleLibraries.filter { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }.map(Long::toInt)
            if (ids.isEmpty()) return Result(0, emptyList())
            builder.add(IntPoint.newSetQuery(FieldNames.FOLDER_ID, *ids.toIntArray()), Occur.FILTER)
        }
        val luceneQuery = builder.build()
        val searcher = indexManager.getSearcher(IndexType.LYRICS) ?: return Result(0, emptyList())
        try {
            val total = searcher.count(luceneQuery).toLong()
            if (total == 0L || offset.toLong() >= total) return Result(total, emptyList())
            return Result(total, collectPage(searcher, luceneQuery, offset, limit))
        } finally {
            indexManager.release(IndexType.LYRICS, searcher)
        }
    }

    private fun collectPage(searcher: IndexSearcher, query: Query, offset: Int, limit: Int): List<Int> {
        val requestedEnd = offset.toLong() + limit
        var after: ScoreDoc? = null
        var seen = 0L
        val ids = ArrayList<Int>(limit)
        while (seen < requestedEnd) {
            val batch = searcher.searchAfter(after, query, BATCH_SIZE)
            if (batch.scoreDocs.isEmpty()) break
            for (hit in batch.scoreDocs) {
                if (seen >= offset && ids.size < limit) ids += searcher.doc(hit.doc).get(FieldNames.ID).toInt()
                seen++
            }
            after = batch.scoreDocs.last()
            if (batch.scoreDocs.size < BATCH_SIZE) break
        }
        return ids
    }

    data class Result(val totalHits: Long, val trackIds: List<Int>)

    companion object {
        private const val BATCH_SIZE = 256
    }
}
