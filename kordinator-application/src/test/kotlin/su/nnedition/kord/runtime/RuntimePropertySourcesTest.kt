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
    fun homeFromFileDeterminesDefaultsWithoutReadingAnotherFile() {
        val settings = Files.createDirectory(home.resolve("libresonic"))
        val data = Files.createDirectory(home.resolve("data"))
        val file = Properties().apply { setProperty("kordinator.home", data.toString()) }
        Files.newOutputStream(settings.resolve("libresonic.properties")).use { file.store(it, null) }
        Files.writeString(data.resolve("kordinator.properties"), "origin=second-file\n")

        val config = loader.load(null, null, mapOf("LIBRESONIC_HOME" to settings.toString()), Properties())
        assertFalse(config.containsKey("origin"))
        assertEquals(data, config.kordinatorHome)
        assertEquals(data.resolve("kordinator.log").toString(), config.logFile)
        assertEquals(data.resolve("rollback.sql").toString(), config.liquibaseRollbackFile)
        assertTrue(config.databaseUrl!!.startsWith("jdbc:hsqldb:file:${data.resolve("db/kordinator")};"))
    }

    @Test
    fun customPoolOptionsKeepLayerPriorityAndCanonicalNamesWinWithinOneLayer() {
        val key = RuntimeConfiguration.DATABASE_HIKARI_PREFIX + "pool-name"
        val alias = "spring.datasource.hikari.pool-name"
        val app = Properties().apply { setProperty(key, "app") }
        val legacy = loader.load(arrayOf("--$alias=cli"), null, null, app, emptyMap())
        val both = loader.load(arrayOf("--$alias=cli", "--$key=canonical"), null, null, app, emptyMap())
        assertEquals("cli", legacy.getProperty(key))
        assertEquals("canonical", both.getProperty(key))
    }
}
