package su.nnedition.kord.runtime

import su.nnedition.kord.dao.user.CatalogPreferenceMigration
import java.util.Objects
import javax.sql.DataSource

internal class RuntimePersistenceComposition(
    private val context: RuntimeCompositionContext,
) : RuntimePersistenceComponents {
    private var catalogSource: DataSource? = null
    private var catalogMigrated = false
    private var graph: PersistenceGraph? = null
    private var accountSource: DataSource? = null
    private var server: ServerPersistence? = null

    override fun createServerPersistence(): ServerPersistence = synchronized(context.lock) {
        server?.let { return@synchronized it }
        val catalog = createPersistenceGraph()
        val accounts = accountSource ?: openAccountPool()
        RuntimeLiquibaseMigrator.updateAccounts(accounts)
        CatalogPreferenceMigration(catalog.dataSource, accounts).migrate()
        ServerPersistence(catalog, accounts).also { server = it }
    }

    private fun openAccountPool(): DataSource {
        val database = KordinatorDatabase.connect(context.configuration)
        context.lifecycleRegistry.registerShutdown("database", database)
        accountSource = database.dataSource
        return database.dataSource
    }

    fun userSettings() = synchronized(context.lock) {
        server?.userSettings ?: requireGraph("SettingsService").userSettings
    }

    override fun createDataSource(): DataSource = synchronized(context.lock) {
        catalogSource ?: adopt(RuntimeDataSourceFactory.create(context.configuration)).also { source ->
            // Предоставленный извне каталог никогда не используем для хранения учётных записей.
            if (RuntimeDataSourceFactory.canShareCatalogPool(context.configuration)) accountSource = source
        }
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
