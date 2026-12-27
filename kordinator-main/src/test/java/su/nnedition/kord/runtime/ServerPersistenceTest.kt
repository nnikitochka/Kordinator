package su.nnedition.kord.runtime

import com.zaxxer.hikari.HikariDataSource
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import liquibase.exception.LiquibaseException
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.audit.AuditEventFilter
import su.nnedition.kord.health.Status
import su.nnedition.kord.security.LocalAuthService

class ServerPersistenceTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun directConfigurationAndNormalStartupShareTheSameFileAcrossRestarts() {
        val direct = RuntimeConfiguration(mapOf("kordinator.home" to home.toString()))
        val loaded = RuntimeConfigurationLoader().load(
            arrayOf("--kordinator.home=$home"), Properties(), emptyMap(), Properties(), emptyMap(),
        )
        val initial = RuntimeCompositionRoot(direct)
        val token = initial.lifecycleRegistry.use { lifecycle ->
            val server = initial.createServerPersistence()
            val accounts = accountPool(lifecycle)
            assertEquals(loaded.databaseUrl, accounts.jdbcUrl)
            assertEquals(accounts.jdbcUrl, (initial.createDataSource() as HikariDataSource).jdbcUrl)
            val auth = LocalAuthService(server.auth)
            auth.createInitialAdmin("owner", "test account password")
            auth.login("owner", "test account password")!!.token
        }
        assertTrue(Files.isRegularFile(home.resolve("db/kordinator.properties")))
        val restarted = RuntimeCompositionRoot(loaded)
        restarted.withPools {
            val auth = LocalAuthService(restarted.createServerPersistence().auth)
            assertEquals("owner", auth.authenticate(token)?.username)
        }
    }

    @Test
    fun memoryDatabaseUsesSeparatePoolSettingsWithoutCreatingLocalFiles() {
        val database = url()
        val configuration = RuntimeConfigurationLoader().load(
            arrayOf("--kordinator.home=$home"), Properties(),
            mapOf(
                "KORDINATOR_DATABASE_URL" to database,
                "KORDINATOR_DATABASE_POOL_MAX_SIZE" to "4",
                "KORDINATOR_DATABASE_POOL_MIN_IDLE" to "2",
                "KORDINATOR_DATABASE_HIKARI_MAXIMUM_POOL_SIZE" to "3",
            ),
            Properties(), emptyMap(),
        )
        KordinatorDatabase.connect(configuration).use { accounts ->
            (RuntimeDataSourceFactory.create(configuration) as HikariDataSource).use { catalog ->
                assertEquals(database, accounts.dataSource.jdbcUrl)
                assertEquals(database, catalog.jdbcUrl)
                assertEquals(4, accounts.dataSource.maximumPoolSize)
                assertEquals(2, accounts.dataSource.minimumIdle)
                assertEquals(3, catalog.maximumPoolSize)
            }
        }
        assertFalse(Files.exists(home.resolve("db")))
    }

    @Test
    fun concurrentStartupReusesBothPoolsAndTheCatalogGraph() {
        val root = runtime()
        val lifecycle = root.lifecycleRegistry
        val workers = Executors.newFixedThreadPool(4)
        val barrier = CyclicBarrier(4)
        val pools = try {
            val requests = List(4) {
                workers.submit(Callable {
                    barrier.await(10, TimeUnit.SECONDS)
                    root.createServerPersistence()
                })
            }
            val server = requests.first().get(60, TimeUnit.SECONDS)
            requests.forEach { assertSame(server, it.get(60, TimeUnit.SECONDS)) }
            val catalog = root.createPersistenceGraph()
            assertSame(catalog.daos, server.media)
            assertSame(catalog.transactionManager, catalog.jdbcHelper.getTransactionManager())
            assertSame(catalog.healthIndicator, server.healthIndicator)
            assertEquals(Status.UP, server.healthIndicator.health().status)
            assertTrue(LocalAuthService(server.auth).requiresInitialAdmin())
            assertFalse(server.media.lyricsMetadataDao.hasLyrics(1))
            assertEquals(listOf("database", "dataSource"), lifecycle.getShutdownItems().map { it.name() })
            pools(lifecycle)
        } finally {
            workers.shutdownNow()
            lifecycle.shutdown()
        }
        pools.forEach { assertTrue(it.isClosed) }
    }

    @Test
    fun distinctPoolsKeepAccountAndCatalogSchemasSeparate() {
        val root = runtime("kordinator.database.hikari.jdbc-url" to url())
        root.withPools {
            val server = root.createServerPersistence()
            val catalog = root.createDataSource() as HikariDataSource
            val accounts = accountPool(it)
            assertTrue(catalog.hasTable("MEDIA_FILE"))
            assertFalse(catalog.hasTable("LOCAL_USER"))
            assertTrue(accounts.hasTable("LOCAL_USER"))
            assertFalse(accounts.hasTable("MEDIA_FILE"))
            assertFalse(server.media.lyricsMetadataDao.hasLyrics(1))
            assertTrue(server.audit.list(AuditEventFilter()).events.isEmpty())
            assertFalse(server.scans.hasActiveJob(1))
            val userId = LocalAuthService(server.auth).createInitialAdmin("owner", "test account password")
            server.userSettings.modify(userId) { settings -> settings.showNowPlayingEnabled = false }
            assertFalse(server.userSettings.get(userId, "owner").showNowPlayingEnabled)
        }
    }

    @Test
    fun disablingCatalogMigrationsDoesNotDisableAccountSetup() {
        val root = runtime(RuntimeConfiguration.DATABASE_MIGRATION_ENABLED_KEY to "false")
        root.withPools {
            val server = root.createServerPersistence()
            assertFalse((root.createDataSource() as HikariDataSource).hasTable("MEDIA_FILE"))
            assertTrue(LocalAuthService(server.auth).requiresInitialAdmin())
        }
    }

    @Test
    fun failedMigrationLeavesBothPoolsRegisteredForShutdown() {
        val root = runtime(RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY to "missing-catalog.xml")
        root.withPools {
            assertFailsWith<LiquibaseException> { root.createServerPersistence() }
            assertFalse(accountPool(it).hasTable("LOCAL_USER"))
            assertFailsWith<IllegalStateException> { root.createMediaFolderService() }
        }
    }

    private fun runtime(vararg overrides: Pair<String, String>): RuntimeCompositionRoot {
        val properties = mapOf(
            "kordinator.home" to home.toString(),
            RuntimeConfiguration.DATABASE_URL_KEY to url(),
            RuntimeConfiguration.DATABASE_MIGRATION_MYSQL_VARCHAR_LIMIT_KEY to "255",
            RuntimeConfiguration.DATABASE_MIGRATION_DEFAULT_MUSIC_FOLDER_KEY to home.resolve("music").toString(),
            "kordinator.database.pool.max-size" to "2",
            "kordinator.database.hikari.maximum-pool-size" to "2",
        ) + overrides
        return RuntimeCompositionRoot(RuntimeConfiguration(properties))
    }

    private fun url() = "jdbc:hsqldb:mem:server_${UUID.randomUUID()};shutdown=true;hsqldb.tx=mvcc;" +
        "sql.enforce_size=false;sql.char_literal=false;sql.nulls_first=false;sql.pad_space=false"

    private fun HikariDataSource.hasTable(name: String): Boolean = connection.use { connection ->
        connection.metaData.getTables(null, "PUBLIC", name, arrayOf("TABLE")).use { it.next() }
    }

    private fun accountPool(lifecycle: LifecycleRegistry): HikariDataSource =
        (lifecycle.getShutdownItems().single { it.name() == "database" }.closeable() as KordinatorDatabase).dataSource

    private fun pools(lifecycle: LifecycleRegistry): List<HikariDataSource> {
        val catalog = lifecycle.getShutdownItems().single { it.name() == "dataSource" }.closeable() as HikariDataSource
        return listOf(catalog, accountPool(lifecycle))
    }

    private fun RuntimeCompositionRoot.withPools(block: (LifecycleRegistry) -> Unit) {
        val resources = lifecycleRegistry.use {
            block(it)
            pools(it)
        }
        resources.forEach { assertTrue(it.isClosed) }
    }
}
