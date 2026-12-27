package su.nnedition.kord.runtime

import com.zaxxer.hikari.HikariDataSource
import javax.sql.DataSource

/** Пул базы данных учётных записей, принадлежащий серверному процессу Kordinator. */
class KordinatorDatabase private constructor(
    val dataSource: HikariDataSource,
) : AutoCloseable {
    fun migrate() = migrate(dataSource)

    override fun close() = dataSource.close()

    companion object {
        fun connect(configuration: RuntimeConfiguration): KordinatorDatabase =
            KordinatorDatabase(RuntimeDataSourceFactory.createAccounts(configuration))

        fun migrate(dataSource: DataSource) = RuntimeLiquibaseMigrator.updateAccounts(dataSource)
    }
}
