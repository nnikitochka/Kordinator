package su.nnedition.kord.runtime

import java.util.Objects
import javax.sql.DataSource

internal class RuntimePersistenceComposition(
    private val context: RuntimeCompositionContext,
) : RuntimePersistenceComponents {
    private var catalogSource: DataSource? = null
    private var catalogMigrated = false
    private var graph: PersistenceGraph? = null

    override fun createDataSource(): DataSource = synchronized(context.lock) {
        catalogSource ?: adopt(RuntimeDataSourceFactory.create(context.configuration))
    }

    private fun adopt(source: DataSource): DataSource {
        val existing = catalogSource
        if (existing != null) {
            check(existing === source) { "Runtime composition root already owns another DataSource" }
            return existing
        }
        if (source is AutoCloseable) context.lifecycleRegistry.registerShutdown("dataSource", source)
        catalogSource = source
        return source
    }

    override fun migrateDatabase() = synchronized(context.lock) {
        if (!catalogMigrated) {
            RuntimeLiquibaseMigrator.update(context.configuration, createDataSource())
            catalogMigrated = true
        }
    }

    override fun createPersistenceGraph(): PersistenceGraph = synchronized(context.lock) {
        migrateDatabase()
        createPersistenceGraph(createDataSource())
    }

    override fun createPersistenceGraph(dataSource: DataSource?): PersistenceGraph = synchronized(context.lock) {
        val source = adopt(Objects.requireNonNull(dataSource, "dataSource")!!)
        graph ?: PersistenceGraph(source).also { graph = it }
    }

    fun requireGraph(consumer: String): PersistenceGraph = synchronized(context.lock) {
        checkNotNull(graph) { "Persistence graph must be created before $consumer" }
    }
}
