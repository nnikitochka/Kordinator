package su.nnedition.kord.runtime

import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.util.Properties
import java.util.UUID
import liquibase.exception.LiquibaseException
import org.hsqldb.jdbc.JDBCDataSource
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class RuntimeLiquibaseMigratorTest {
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
    fun `canonical hikari options override legacy Spring aliases`() {
        val configuration = RuntimeConfiguration(
            mapOf(
                "spring.datasource.url" to "jdbc:hsqldb:mem:runtime_hikari_aliases",
                "spring.datasource.username" to "sa",
                "spring.datasource.password" to "",
                "spring.datasource.hikari.maximum-pool-size" to "5",
                "kordinator.database.hikari.maximum-pool-size" to "9",
            ),
        )
        val dataSource = RuntimeDataSourceFactory.create(configuration) as com.zaxxer.hikari.HikariDataSource
        try {
            assertEquals(9, dataSource.hikariConfigMXBean.maximumPoolSize)
        } finally {
            dataSource.close()
        }
    }

    @Test
    fun `migrates the production schema from runtime configuration`() {
        val configuration = RuntimeConfiguration(
            mapOf(
                "spring.datasource.url" to "jdbc:hsqldb:mem:runtime_liquibase_migrator;hsqldb.tx=mvcc;sql.enforce_size=false;sql.char_literal=false;sql.nulls_first=false",
                "spring.datasource.driver-class-name" to "org.hsqldb.jdbc.JDBCDriver",
                "spring.datasource.username" to "sa",
                "spring.datasource.password" to "",
                "spring.liquibase.change-log" to "classpath:liquibase/db-changelog.xml",
                "spring.liquibase.parameters.mysqlVarcharLimit" to "255",
                "spring.liquibase.parameters.defaultMusicFolder" to "/music",
            ),
        )
        val dataSource = RuntimeDataSourceFactory.create(configuration) as com.zaxxer.hikari.HikariDataSource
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
