package su.nnedition.kord.runtime

import com.zaxxer.hikari.HikariDataSource
import java.util.Properties
import org.hsqldb.jdbc.JDBCDataSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RuntimeLiquibaseMigratorTest {
    @Test
    fun hikariPoolSizeUsesRuntimeEnvironment() {
        val url = "jdbc:hsqldb:mem:runtime_hikari;shutdown=true"
        val configuration = RuntimeConfigurationLoader().load(
            null, Properties(),
            mapOf(
                "KORDINATOR_DATABASE_URL" to url,
                "KORDINATOR_DATABASE_HIKARI_MAXIMUM_POOL_SIZE" to "9",
            ),
            Properties(), emptyMap(),
        )
        (RuntimeDataSourceFactory.create(configuration) as HikariDataSource).use { pool ->
            assertEquals(9, pool.hikariConfigMXBean.maximumPoolSize)
            assertEquals(url, pool.jdbcUrl)
        }
    }

    @Test
    fun disabledMigrationsDoNotOpenAConnection() {
        val configuration = RuntimeConfiguration(mapOf(RuntimeConfiguration.DATABASE_MIGRATION_ENABLED_KEY to "false"))
        RuntimeLiquibaseMigrator.update(configuration, JDBCDataSource())
    }

    @Test
    fun `migrates the production schema from runtime configuration`() {
        val configuration = RuntimeConfiguration(
            mapOf(
                RuntimeConfiguration.DATABASE_URL_KEY to "jdbc:hsqldb:mem:runtime_liquibase_migrator;hsqldb.tx=mvcc;sql.enforce_size=false;sql.char_literal=false;sql.nulls_first=false",
                RuntimeConfiguration.DATABASE_DRIVER_KEY to "org.hsqldb.jdbc.JDBCDriver",
                RuntimeConfiguration.DATABASE_USERNAME_KEY to "sa",
                RuntimeConfiguration.DATABASE_PASSWORD_KEY to "",
                RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY to "classpath:liquibase/db-changelog.xml",
                RuntimeConfiguration.DATABASE_MIGRATION_MYSQL_VARCHAR_LIMIT_KEY to "255",
                RuntimeConfiguration.DATABASE_MIGRATION_DEFAULT_MUSIC_FOLDER_KEY to "/music",
            ),
        )
        val dataSource = RuntimeDataSourceFactory.create(configuration) as HikariDataSource
        try {
            RuntimeLiquibaseMigrator.update(configuration, dataSource)
            dataSource.connection.use { connection ->
                connection.createStatement().use { statement ->
                    statement.executeQuery("SELECT COUNT(*) FROM music_folder").use { result ->
                        assertTrue(result.next())
                        assertEquals(0, result.getInt(1))
                    }
                }
            }
        } finally {
            dataSource.close()
        }
    }
}
