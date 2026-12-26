package su.nnedition.kord.runtime

import javax.sql.DataSource

/** Database resources owned by one runtime. */
interface RuntimePersistenceComponents {
    fun createServerPersistence(): ServerPersistence
    fun createDataSource(): DataSource
    fun migrateDatabase()
    fun createPersistenceGraph(): PersistenceGraph

    /** Adopt an externally configured catalog without running its migrations. */
    fun createPersistenceGraph(dataSource: DataSource?): PersistenceGraph
}
