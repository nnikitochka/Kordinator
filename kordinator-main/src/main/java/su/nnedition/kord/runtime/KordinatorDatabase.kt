package su.nnedition.kord.runtime

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.nio.file.Files
import javax.sql.DataSource

/** Пул базы данных учётных записей, принадлежащий серверному процессу Kordinator. */
class KordinatorDatabase private constructor(
    val dataSource: HikariDataSource,
) : AutoCloseable {
    fun migrate() = migrate(dataSource)

    override fun close() = dataSource.close()

    companion object {
        fun connect(configuration: RuntimeConfiguration): KordinatorDatabase {
            val home = configuration.kordinatorHome
            val defaultDatabase = home.resolve("db/youamp")
            Files.createDirectories(defaultDatabase.parent)

            val hikari = HikariConfig().apply {
                jdbcUrl = configuration.getProperty(
                    RuntimeConfiguration.DATABASE_URL_KEY,
                    "jdbc:hsqldb:file:$defaultDatabase;hsqldb.default_table_type=cached;hsqldb.cache_rows=100000;hsqldb.cache_size=65536;hsqldb.applog=0",
                )
                driverClassName = configuration.getProperty(RuntimeConfiguration.DATABASE_DRIVER_KEY, "org.hsqldb.jdbc.JDBCDriver")
                username = configuration.getProperty(RuntimeConfiguration.DATABASE_USERNAME_KEY, "sa")
                password = configuration.getProperty(RuntimeConfiguration.DATABASE_PASSWORD_KEY, "")
                maximumPoolSize = configuration.getIntProperty("kordinator.database.pool.max-size", 8)
                minimumIdle = configuration.getIntProperty("kordinator.database.pool.min-idle", 1)
                poolName = "kordinator-db"
            }
            return KordinatorDatabase(HikariDataSource(hikari))
        }

        fun migrate(dataSource: DataSource) = RuntimeLiquibaseMigrator.updateAccounts(dataSource)
    }
}
