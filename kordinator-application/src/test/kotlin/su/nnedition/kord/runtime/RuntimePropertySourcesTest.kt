package su.nnedition.kord.runtime

import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.apache.commons.configuration2.BaseConfiguration
import org.junit.jupiter.api.io.TempDir

class RuntimePropertySourcesTest {
    private val loader = RuntimeConfigurationLoader()

    @TempDir
    lateinit var home: Path

    @Test
    fun lastArgumentWinsAndOnlyTheFirstEqualsSeparatesTheValue() {
        val arguments = arrayOf(null, "ignored", "--mode", "first", "--flag", "--mode= a=b ", "--blank=")
        val parsed = RuntimeConfigurationLoader.parseCliArgs(arguments)
        assertEquals(mapOf("mode" to "a=b", "flag" to "true", "blank" to ""), parsed)
        assertTrue(RuntimeConfigurationLoader.parseCliArgs(null).isEmpty())
    }

    @Test
    fun exactEnvironmentKeyWinsAndRelaxedKeysWorkForDashedDefaults() {
        val environment = mapOf(
            "kordinator.http.port" to "4040",
            "KORDINATOR_HTTP_PORT" to "8080",
            "KORDINATOR_DATABASE_MIGRATIONS_CHANGE_LOG" to "env.xml",
        )
        val file = mapOf(RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY to "file.xml")
        val config = loader.load(null, null, environment, Properties(), file)
        assertEquals("4040", config.getProperty("kordinator.http.port"))
        assertEquals("8080", config.getProperty("KORDINATOR_HTTP_PORT"))
        assertEquals("env.xml", config.getProperty(RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY))
    }

    @Test
    fun explicitFileOverridesSkipDiskEvenWhenEmpty() {
        Files.writeString(home.resolve("kordinator.properties"), "origin=disk\n")
        val args = arrayOf("--kordinator.home=$home")
        val supplied = BaseConfiguration().apply { setProperty("origin", "supplied") }
        assertEquals("disk", loader.load(args, null, null, Properties()).getProperty("origin"))
        assertEquals("supplied", loader.load(args, null, null, Properties(), supplied).getProperty("origin"))
        assertFalse(loader.load(args, null, null, Properties(), emptyMap()).containsKey("origin"))
        assertFalse(loader.load(args, null, null, Properties(), kordinatorConfig = null).containsKey("origin"))
    }

    @Test
    fun environmentHomeSelectsOnlyTheKordinatorFile() {
        val settings = Files.createDirectory(home.resolve("archive"))
        Files.writeString(settings.resolve("archive.properties"), "origin=other\n")
        Files.writeString(settings.resolve("kordinator.properties"), "origin=server\n")

        val config = loader.load(null, null, mapOf("KORDINATOR_HOME" to settings.toString()), Properties())
        assertEquals("server", config.getProperty("origin"))
        assertEquals(settings, config.kordinatorHome)
        assertEquals(settings.resolve("kordinator.log").toString(), config.logFile)
        assertTrue(config.databaseUrl.startsWith("jdbc:hsqldb:file:${settings.resolve("db/kordinator")};"))
    }

    @Test
    fun homeFromFileDeterminesDefaultsWithoutReadingAnotherFile() {
        val data = Files.createDirectory(home.resolve("data"))
        Files.writeString(data.resolve("kordinator.properties"), "origin=second-file\n")

        val config = loader.load(null, null, emptyMap(), Properties(), mapOf("kordinator.home" to data.toString()))
        assertFalse(config.containsKey("origin"))
        assertEquals(data, config.kordinatorHome)
        assertEquals(data.resolve("kordinator.log").toString(), config.logFile)
        assertEquals(data.resolve("rollback.sql").toString(), config.liquibaseRollbackFile)
        assertTrue(config.databaseUrl.startsWith("jdbc:hsqldb:file:${data.resolve("db/kordinator")};"))
    }

    @Test
    fun poolOptionsAndMigrationParametersKeepLayerPriority() {
        val prefix = RuntimeConfiguration.DATABASE_HIKARI_PREFIX
        val params = RuntimeConfiguration.DATABASE_MIGRATION_PARAMETERS_PREFIX
        val app = Properties().apply {
            setProperty("${prefix}pool-name", "app")
            setProperty("${params}customValue", "app")
        }
        val config = loader.load(
            arrayOf("--${prefix}pool-name=cli", "--${params}customValue=cli"),
            null, emptyMap(), app, mapOf("${prefix}connection-timeout" to "10000"),
        )
        assertEquals("cli", config.getProperty("${prefix}pool-name"))
        assertEquals("10000", config.getProperty("${prefix}connection-timeout"))
        assertEquals("cli", config.getProperty("${params}customValue"))
    }

    @Test
    fun databaseEnvironmentKeysWorkWithoutMatchingFileProperties() {
        val config = loader.load(null, null, mapOf(
            "KORDINATOR_DATABASE_JNDI_NAME" to "java:comp/env/jdbc/music",
            "KORDINATOR_DATABASE_HIKARI_MAXIMUM_POOL_SIZE" to "9",
            "KORDINATOR_DATABASE_MIGRATIONS_PARAMETERS_MYSQLVARCHARLIMIT" to "512",
        ), Properties(), emptyMap())
        assertEquals("java:comp/env/jdbc/music", config.databaseJndiName)
        assertEquals("9", config.getProperty(RuntimeConfiguration.DATABASE_HIKARI_PREFIX + "maximum-pool-size"))
        assertEquals(512, config.liquibaseMysqlVarcharLimit)
    }
}
