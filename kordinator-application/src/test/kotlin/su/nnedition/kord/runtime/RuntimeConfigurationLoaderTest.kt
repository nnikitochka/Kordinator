package su.nnedition.kord.runtime

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Properties

class RuntimeConfigurationLoaderTest {
    private val loader = RuntimeConfigurationLoader()

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun loadsKordinatorPropertiesFromConfiguredHomeAndKeepsHigherPrecedence() {
        val home = Files.createDirectory(tempDir.resolve("configured-home"))
        val file = Properties().apply {
            setProperty("kordinator.http.port", "9091")
            setProperty("logging.file.name", home.resolve("from-file.log").toString())
        }
        Files.newOutputStream(home.resolve("kordinator.properties")).use { file.store(it, null) }
        val application = Properties().apply { setProperty("kordinator.home", home.toString()) }

        val fromFile = loader.load(emptyArray(), Properties(), emptyMap(), application)
        val fromCli = loader.load(arrayOf("--kordinator.http.port=9092"), Properties(), emptyMap(), application)

        assertEquals("9091", fromFile.getProperty("kordinator.http.port"))
        assertEquals(home.resolve("from-file.log").toString(), fromFile.logFile)
        assertEquals("9092", fromCli.getProperty("kordinator.http.port"))
    }

    @Test
    fun loadsAndMasksDatabaseSettingsFromKordinatorProperties() {
        val home = Files.createDirectory(tempDir.resolve("config-home"))
        Files.writeString(
            home.resolve("kordinator.properties"),
            "kordinator.database.url=jdbc:postgresql://db/music\n" +
                "kordinator.database.password=hidden-from-logs\n" +
                "kordinator.database.migrations.parameters.mysqlVarcharLimit=512\n",
        )
        val application = Properties().apply { setProperty("kordinator.home", home.toString()) }

        val config = loader.load(emptyArray(), Properties(), emptyMap(), application)

        assertEquals("jdbc:postgresql://db/music", config.databaseUrl)
        assertEquals("512", config.getProperty(RuntimeConfiguration.DATABASE_MIGRATION_MYSQL_VARCHAR_LIMIT_KEY))
        assertEquals("******", config.asMaskedMap()["kordinator.database.password"])
    }

    @ParameterizedTest(name = "layers: cli={0}, jvm={1}, env={2}, app={3}, file={4} => expected={5}")
    @CsvSource(
        "cli, jvm, env, app, file, cli",
        "none, jvm, env, app, file, jvm",
        "none, none, env, app, file, env",
        "none, none, none, app, file, app",
        "none, none, none, none, file, file",
        "none, none, none, none, none, default-fallback",
    )
    fun precedenceFollowsStrictOrder(
        cliVal: String,
        jvmVal: String,
        envVal: String,
        appVal: String,
        fileVal: String,
        expected: String,
    ) {
        val key = "test.property"
        val cli = if (cliVal == "none") emptyArray() else arrayOf("--$key=$cliVal")
        val jvm = Properties().apply { if (jvmVal != "none") setProperty(key, jvmVal) }
        val env = if (envVal == "none") emptyMap() else mapOf(key to envVal)
        val app = Properties().apply { if (appVal != "none") setProperty(key, appVal) }
        val file = if (fileVal == "none") emptyMap() else mapOf(key to fileVal)

        val config = loader.load(cli, jvm, env, app, file)

        assertEquals(expected, config.getProperty(key, "default-fallback"))
    }

    @Test
    fun relaxedEnvironmentVariablesAreResolved() {
        val env = mapOf(
            "KORDINATOR_DATABASE_URL" to "jdbc:postgresql://localhost:5432/kordinator",
            "KORDINATOR_HOME" to "/custom/kordinator",
            "KORDINATOR_HTTP_PORT" to "9090",
        )

        val config = loader.load(emptyArray(), Properties(), env, Properties())

        assertEquals("jdbc:postgresql://localhost:5432/kordinator", config.getProperty("kordinator.database.url"))
        assertEquals("/custom/kordinator", config.getProperty("kordinator.home"))
        assertEquals(Paths.get("/custom/kordinator"), config.kordinatorHome)
        assertEquals("9090", config.getProperty("kordinator.http.port"))
        assertEquals(9090, config.getIntProperty("kordinator.http.port", 8080))
    }

    @Test
    fun onlyKordinatorKeysConfigureTheDatabaseAndMigrations() {
        val oldKeys = mapOf(
            "spring.datasource.url" to "jdbc:hsqldb:mem:ignored",
            "spring.datasource.driver-class-name" to "unused.Driver",
            "spring.datasource.username" to "unused",
            "spring.datasource.password" to "unused",
            "spring.datasource.jndi-name" to "unused",
            "spring.datasource.hikari.maximum-pool-size" to "20",
            "spring.liquibase.change-log" to "unused.xml",
            "spring.liquibase.parameters.custom" to "unused",
            "spring.liquibase.enabled" to "false",
            "DatabaseConfigEmbedUrl" to "jdbc:hsqldb:mem:alias",
            "database.config.embed.url" to "jdbc:hsqldb:mem:chain",
            "IgnoreFileTimestamps" to "true",
        )
        val direct = RuntimeConfiguration(oldKeys)
        assertNull(direct.getProperty(RuntimeConfiguration.DATABASE_URL_KEY))
        assertTrue(direct.databaseUrl.startsWith("jdbc:hsqldb:file:${direct.kordinatorHome.resolve("db/kordinator")};"))
        assertNull(direct.databaseDriver)
        assertNull(direct.databaseJndiName)
        assertEquals("sa", direct.databaseUsername)
        assertEquals("", direct.databasePassword)
        assertTrue(direct.prefixedOptions(RuntimeConfiguration.DATABASE_HIKARI_PREFIX).isEmpty())
        assertTrue(direct.prefixedOptions(RuntimeConfiguration.DATABASE_MIGRATION_PARAMETERS_PREFIX).isEmpty())

        val app = Properties().apply { setProperty(RuntimeConfiguration.DATABASE_URL_KEY, "jdbc:hsqldb:mem:catalog") }
        val config = loader.load(
            oldKeys.map { (key, value) -> "--$key=$value" }.toTypedArray(), null,
            mapOf("SPRING_DATASOURCE_URL" to "jdbc:hsqldb:mem:env"), app, emptyMap(),
        )
        assertEquals("jdbc:hsqldb:mem:catalog", config.databaseUrl)
        assertEquals("org.hsqldb.jdbc.JDBCDriver", config.databaseDriver)
        assertEquals("sa", config.databaseUsername)
        assertEquals("", config.databasePassword)
        assertNull(config.databaseJndiName)
        assertTrue(config.getBooleanProperty(RuntimeConfiguration.DATABASE_MIGRATION_ENABLED_KEY, false))
        assertEquals("classpath:liquibase/db-changelog.xml", config.getProperty(RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY))
        assertFalse(config.containsKey(RuntimeConfiguration.DATABASE_MIGRATION_PARAMETERS_PREFIX + "custom"))
        assertFalse(config.containsKey(RuntimeConfiguration.DATABASE_HIKARI_PREFIX + "maximum-pool-size"))
        assertFalse(config.containsKey("FullScan"))
        assertEquals("******", config.asMaskedMap()["spring.datasource.password"])
    }

    @Test
    fun defaultEmbeddedDatabaseUrlHasOptionsRequiredByTheLiquibaseSchema() {
        val config = loader.load(emptyArray(), Properties(), emptyMap(), Properties(), emptyMap())

        assertTrue(config.databaseUrl.contains("sql.enforce_size=false"))
        assertTrue(config.databaseUrl.contains("sql.char_literal=false"))
        assertTrue(config.databaseUrl.contains("sql.nulls_first=false"))
        assertTrue(config.databaseUrl.contains("sql.pad_space=false"))
    }

    @Test
    fun cliArgumentsParsingHandlesVariousFormats() {
        val args = arrayOf("--kordinator.http.port=8080", "--kordinator.home", "/opt/kordinator", "--feature.enabled")

        val parsed = RuntimeConfigurationLoader.parseCliArgs(args)
        assertEquals("8080", parsed["kordinator.http.port"])
        assertEquals("/opt/kordinator", parsed["kordinator.home"])
        assertEquals("true", parsed["feature.enabled"])
    }

    @Test
    fun typeConversionsAndInvalidHandling() {
        val jvm = Properties().apply {
            setProperty("int.valid", "4040")
            setProperty("int.invalid", "not-a-number")
            setProperty("bool.true", "true")
            setProperty("bool.yes", "yes")
            setProperty("bool.one", "1")
            setProperty("bool.false", "false")
            setProperty("bool.invalid", "maybe")
        }

        val config = loader.load(emptyArray(), jvm, emptyMap(), Properties(), emptyMap())

        assertEquals(4040, config.getIntProperty("int.valid", 1000))
        assertEquals(1000, config.getIntProperty("int.invalid", 1000))
        assertEquals(1000, config.getIntProperty("int.missing", 1000))
        assertTrue(config.getBooleanProperty("bool.true", false))
        assertTrue(config.getBooleanProperty("bool.yes", false))
        assertTrue(config.getBooleanProperty("bool.one", false))
        assertFalse(config.getBooleanProperty("bool.false", true))
        assertFalse(config.getBooleanProperty("bool.invalid", false))
        assertTrue(config.getBooleanProperty("bool.missing", true))
    }

    @Test
    fun emptyPropertyDoesNotFallBackToLowerLayer() {
        val jvm = Properties().apply { setProperty("empty.prop", "") }
        val app = Properties().apply { setProperty("empty.prop", "from-app") }

        val config = loader.load(emptyArray(), jvm, emptyMap(), app, emptyMap())

        assertEquals("", config.getProperty("empty.prop"))
        assertEquals("", config.getProperty("empty.prop", "fallback"))
    }

    @Test
    fun secretMaskingHidesSensitiveKeys() {
        val props = Properties().apply {
            setProperty("kordinator.database.password", "secretPassword123")
            setProperty("service.clientSecret", "secret")
            setProperty("server.remember-me-key", "mySuperKey")
            setProperty("service.managerPassword", "managerPass")
            setProperty("kordinator.http.port", "8080")
            setProperty("kordinator.home", "/var/kordinator")
        }

        val config = loader.load(emptyArray(), props, emptyMap(), Properties(), emptyMap())
        val masked = config.asMaskedMap()

        assertEquals("******", masked["kordinator.database.password"])
        assertEquals("******", masked["service.clientSecret"])
        assertEquals("******", masked["server.remember-me-key"])
        assertEquals("******", masked["service.managerPassword"])
        // Неконфиденциальные ключи остаются без маскирования
        assertEquals("8080", masked["kordinator.http.port"])
        assertEquals("/var/kordinator", masked["kordinator.home"])
    }

    @Test
    fun loggingDefaultLocationAndOverrides() {
        val props = Properties().apply { setProperty("kordinator.home", "/tmp/kordinator-test") }
        val config = loader.load(emptyArray(), props, emptyMap(), Properties(), emptyMap())

        assertEquals("/tmp/kordinator-test/kordinator.log", config.logFile)

        props.setProperty("logging.file.name", "/var/log/kordinator/custom.log")
        val configOverridden = loader.load(emptyArray(), props, emptyMap(), Properties(), emptyMap())

        assertEquals("/var/log/kordinator/custom.log", configOverridden.logFile)
    }

    @Test
    fun runtimeLoaderExposesApplicationConfigurationWithoutFrameworkAdapters() {
        val application = Properties().apply {
            setProperty("kordinator.http.port", "7070")
            setProperty("kordinator.database.username", "testuser")
            setProperty("kordinator.database.password", "testpass")
            setProperty("management.endpoint.health.status.order", "FATAL,DOWN,UP")
        }

        val configuration = loader.load(emptyArray(), Properties(), emptyMap(), application, emptyMap())

        assertEquals("7070", configuration.getProperty("kordinator.http.port"))
        assertEquals("testuser", configuration.databaseUsername)
        assertEquals("testpass", configuration.databasePassword)
        assertEquals(listOf("FATAL", "DOWN", "UP"), configuration.getHealthStatusOrder())
        assertTrue(configuration.containsKey("kordinator.http.port"))
        assertFalse(configuration.containsKey("nonexistent"))
        assertEquals("******", configuration.asMaskedMap()["kordinator.database.password"])
    }
}
