package su.nnedition.kord.runtime

import com.zaxxer.hikari.HikariDataSource
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.util.Properties
import java.util.UUID
import liquibase.database.core.HsqlDatabase
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.LiquibaseException
import org.hsqldb.jdbc.JDBCDataSource
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.runtime.migrations.DropConstraintWithoutName

class RuntimeLiquibaseMigratorTest {
    @Test
    fun onlyDropsMatchingConstraintsInTheCurrentSchema() {
        val source = JDBCDataSource().apply {
            setUrl("jdbc:hsqldb:mem:${UUID.randomUUID()};shutdown=true")
            user = "sa"
        }
        source.connection.use { connection ->
            val database = HsqlDatabase().apply { this.connection = JdbcConnection(connection) }
            val change = DropConstraintWithoutName().apply {
                setTableName("media_file")
                setColumns("path")
                setConstraintType("unique")
            }
            connection.createStatement().use { sql ->
                sql.execute("CREATE SCHEMA other AUTHORIZATION DBA")
                sql.execute("CREATE TABLE other.media_file(path VARCHAR(32) UNIQUE)")
                sql.execute("CREATE TABLE media_file(folder_id INT, path VARCHAR(32), UNIQUE(folder_id, path))")
                assertTrue(change.generateStatements(database)!!.isEmpty())
                sql.execute("ALTER TABLE media_file ADD CONSTRAINT path_only UNIQUE(path)")
                assertEquals(1, change.generateStatements(database)!!.size)
            }
        }
    }

    @Test
    fun extractsAvatarsIntoEachCatalogHome(@TempDir temp: Path) {
        val unrelated = temp.resolve("jvm")
        val previous = System.setProperty("kordinator.home", unrelated.toString())
        try {
            for (name in listOf("first server", "второй")) {
                val home = temp.resolve(name)
                val bytes = name.toByteArray()
                withAvatar(home, bytes) { connection, migrate ->
                    migrate()
                    assertArrayEquals(bytes, Files.readAllBytes(home.resolve("avatars/user1/portrait.png")))
                    connection.metaData.getColumns(null, "PUBLIC", "CUSTOM_AVATAR", "DATA").use {
                        assertFalse(it.next())
                    }
                    migrate()
                    assertEquals(unrelated.toString(), System.getProperty("kordinator.home"))
                    assertFalse(Files.exists(unrelated))
                }
            }
        } finally {
            if (previous == null) System.clearProperty("kordinator.home") else System.setProperty("kordinator.home", previous)
        }
    }

    @Test
    fun conflictingFilePreservesTheOriginalDataAndAllowsRetry(@TempDir home: Path) {
        val file = Files.createDirectories(home.resolve("avatars/user1")).resolve("portrait.png")
        Files.writeString(file, "existing")
        val bytes = "original".toByteArray()
        withAvatar(home, bytes) { connection, migrate ->
            assertThrows(LiquibaseException::class.java) { migrate() }
            assertEquals("existing", Files.readString(file))
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT data FROM custom_avatar").use { rows ->
                    assertTrue(rows.next())
                    assertArrayEquals(bytes, rows.getBytes(1))
                }
            }
            Files.write(file, bytes)
            migrate()
            assertArrayEquals(bytes, Files.readAllBytes(file))
            connection.metaData.getColumns(null, "PUBLIC", "CUSTOM_AVATAR", "DATA").use { assertFalse(it.next()) }
        }
    }

    private fun withAvatar(home: Path, bytes: ByteArray, test: (Connection, () -> Unit) -> Unit) {
        val configuration = RuntimeConfigurationLoader().load(
            arrayOf(
                "--kordinator.home=$home",
                "--${RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY}=classpath:liquibase/11.0/avatar-storage.xml",
            ),
            System.getProperties(), emptyMap(), Properties(),
        )
        val source = JDBCDataSource().apply {
            setUrl("jdbc:hsqldb:mem:avatars_${UUID.randomUUID()};shutdown=true")
            setUser("sa")
            setPassword("")
        }
        source.connection.use { connection ->
            connection.createStatement().use { statement ->
                statement.execute("CREATE TABLE system_avatar (path VARCHAR(255))")
                statement.execute(
                    "CREATE TABLE custom_avatar (username VARCHAR(50), name VARCHAR(50), " +
                        "mime_type VARCHAR(50), path VARCHAR(255), data VARBINARY(1024))",
                )
            }
            connection.prepareStatement("INSERT INTO custom_avatar VALUES ('user1', 'portrait', 'image/png', '', ?)").use {
                it.setBytes(1, bytes)
                it.executeUpdate()
            }
            test(connection) { RuntimeLiquibaseMigrator.update(configuration, source) }
        }
    }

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
