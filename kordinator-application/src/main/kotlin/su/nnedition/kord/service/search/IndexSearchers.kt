package su.nnedition.kord.service.search

import org.apache.lucene.index.IndexNotFoundException
import org.apache.lucene.search.IndexSearcher
import org.apache.lucene.search.SearcherManager
import org.apache.lucene.store.FSDirectory
import org.apache.lucene.util.IOUtils
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/** Владеет менеджерами чтения Lucene и каталогами, которые они сами не закрывают. */
internal class IndexSearchers(private val directoryFor: (IndexType) -> Path) : AutoCloseable {
    private val lifecycle = ReentrantReadWriteLock()
    private val opened = ConcurrentHashMap<IndexType, Resource>()
    private var closed = false

    /** Запросы и обновления могут выполняться одновременно, закрытие ждёт возврата всех ссылок. */
    fun <T> withSearcher(type: IndexType, action: (IndexSearcher) -> T): T? = lifecycle.read {
        if (closed) return null
        val resource = try {
            opened[type] ?: open(type) ?: return null
        } catch (_: IndexNotFoundException) {
            LOG.debug("Index {} has no committed segments yet", type)
            return null
        } catch (error: IOException) {
            LOG.error("Failed to open index {}", type, error)
            return null
        }
        val searcher = try {
            resource.manager.acquire()
        } catch (error: IOException) {
            LOG.warn("Failed to acquire IndexSearcher for {}", type, error)
            return null
        }
        try {
            action(searcher)
        } finally {
            try {
                resource.manager.release(searcher)
            } catch (error: IOException) {
                LOG.error("Failed to release IndexSearcher for {}", type, error)
            }
        }
    }

    private fun open(type: IndexType): Resource? {
        val path = directoryFor(type)
        if (!Files.isDirectory(path)) return null
        return opened.computeIfAbsent(type) {
            val directory = FSDirectory.open(path)
            try {
                Resource(directory, SearcherManager(directory, null))
            } catch (failure: Throwable) {
                IOUtils.closeWhileHandlingException(directory)
                throw failure
            }
        }
    }

    fun refresh(type: IndexType) {
        try {
            lifecycle.read {
                opened.computeIfPresent(type) { _, resource ->
                    resource.manager.maybeRefresh()
                    resource
                }
            }
        } catch (error: IOException) {
            LOG.error("Failed to refresh index {}", type, error)
            // Следующий запрос заново откроет индекс с последней доступной фиксации.
            lifecycle.write { opened.remove(type)?.close() }
        }
    }

    override fun close() = lifecycle.write {
        closed = true
        opened.values.forEach { it.close() }
        opened.clear()
    }

    private class Resource(val directory: FSDirectory, val manager: SearcherManager) {
        fun close() {
            try {
                directory.use { manager.close() }
            } catch (error: IOException) {
                LOG.warn("Failed to close index {}", directory, error)
            }
        }
    }

    private companion object {
        val LOG = LoggerFactory.getLogger(IndexSearchers::class.java)
    }
}
