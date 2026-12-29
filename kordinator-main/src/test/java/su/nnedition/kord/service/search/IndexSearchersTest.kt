package su.nnedition.kord.service.search

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.apache.lucene.document.Document
import org.apache.lucene.index.IndexWriter
import org.apache.lucene.index.IndexWriterConfig
import org.apache.lucene.store.FSDirectory
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IndexSearchersTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun firstCommitBecomesSearchableWithoutLoggingAnErrorDuringIndexing() = captureLogs { logs ->
        FSDirectory.open(home).use { directory ->
            IndexWriter(directory, IndexWriterConfig()).use { writer ->
                IndexSearchers { home }.use { searchers ->
                    writer.addDocument(Document())
                    writer.flush()

                    assertNull(searchers.withSearcher(IndexType.SONG) { it.indexReader.numDocs() })
                    assertTrue(logs.list.none { it.level.isGreaterOrEqual(Level.ERROR) })

                    writer.commit()
                    assertEquals(1, searchers.withSearcher(IndexType.SONG) { it.indexReader.numDocs() })
                }
            }
        }
    }

    @Test
    fun brokenCommitStillLogsAnError() = captureLogs { logs ->
        Files.writeString(home.resolve("segments_1"), "invalid index commit")
        IndexSearchers { home }.use { searchers ->
            assertNull(searchers.withSearcher(IndexType.SONG) { it.indexReader.numDocs() })
        }
        assertTrue(logs.list.any { it.level == Level.ERROR && it.message.startsWith("Failed to open index") })
    }

    private fun captureLogs(action: (ListAppender<ILoggingEvent>) -> Unit) {
        val logger = LoggerFactory.getLogger(IndexSearchers::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        logger.addAppender(appender)
        try {
            action(appender)
        } finally {
            logger.detachAppender(appender)
            appender.stop()
        }
    }
}
