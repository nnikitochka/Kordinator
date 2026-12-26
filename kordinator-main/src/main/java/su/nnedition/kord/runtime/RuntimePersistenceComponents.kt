package su.nnedition.kord.runtime

import javax.sql.DataSource

/** Ресурсы базы данных, принадлежащие одному экземпляру среды выполнения. */
interface RuntimePersistenceComponents {
    fun createServerPersistence(): ServerPersistence
    fun createDataSource(): DataSource
    fun migrateDatabase()
    fun createPersistenceGraph(): PersistenceGraph

    /** Подключает настроенный извне каталог, не выполняя его миграции. */
    fun createPersistenceGraph(dataSource: DataSource?): PersistenceGraph
}
