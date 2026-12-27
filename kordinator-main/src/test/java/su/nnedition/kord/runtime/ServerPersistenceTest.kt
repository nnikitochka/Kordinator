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
import su.nnedition.kord.dao.user.CatalogPreferenceMigration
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
            val pool = pools(lifecycle).single()
            assertEquals(loaded.databaseUrl, pool.jdbcUrl)
            assertSame(pool, initial.createDataSource())
            assertTrue(pool.hasTable("LOCAL_USER"))
            assertFalse(pool.hasTable("SYSTEM_AVATAR"))
            assertFalse(pool.hasTable("VERSION"))
            pool.connection.use { connection ->
                connection.createStatement().use { statement ->
                    statement.executeQuery("SELECT id FROM databasechangelog ORDER BY id").use { rows ->
                        val ids = buildList { while (rows.next()) add(rows.getString(1)) }
                        assertEquals(listOf("kordinator-accounts-1", "kordinator-catalog-3"), ids)
                    }
                }
            }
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
        val root = RuntimeCompositionRoot(configuration)
        root.withPools {
            root.createServerPersistence()
            val accounts = accountPool(it)
            val catalog = root.createDataSource() as HikariDataSource
            assertEquals(database, accounts.jdbcUrl)
            assertEquals(database, catalog.jdbcUrl)
            assertEquals(4, accounts.maximumPoolSize)
            assertEquals(2, accounts.minimumIdle)
            assertEquals(3, catalog.maximumPoolSize)
        }
        assertFalse(Files.exists(home.resolve("db")))
    }

    @Test
    fun concurrentStartupReusesOnePoolAndTheCatalogGraph() {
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
            assertEquals(listOf("dataSource"), lifecycle.getShutdownItems().map { it.name() })
            pools(lifecycle)
        } finally {
            workers.shutdownNow()
            lifecycle.shutdown()
        }
        pools.forEach { assertTrue(it.isClosed) }
    }

    @Test
    fun migrationsReuseTheTransactionWithOnlyOneConnection() {
        val root = runtime(
            "kordinator.database.hikari.maximum-pool-size" to "1",
            "kordinator.database.hikari.connection-timeout" to "1500",
        )
        root.withPools { lifecycle ->
            val pool = root.createDataSource() as HikariDataSource
            val server = root.createServerPersistence()
            assertSame(pool, pools(lifecycle).single())
            val owner = LocalAuthService(server.auth).createInitialAdmin("owner", "test account password")
            pool.connection.use { connection ->
                connection.createStatement().use { sql ->
                    for (entity in listOf("album", "artist")) {
                        sql.executeUpdate(
                            "INSERT INTO legacy_favorite_$entity (user_id, library_id, ${entity}_name, created_at) " +
                                "VALUES ($owner, 1, 'Missing', CURRENT_TIMESTAMP)",
                        )
                    }
                }
            }
            CatalogPreferenceMigration(pool, pool).migrate()
            var migrated = false
            server.avatarMigration.migrate("one-connection") { users, _ ->
                assertEquals(owner, users["owner"])
                migrated = true
                true
            }
            assertTrue(migrated)
            pool.connection.use { connection ->
                connection.createStatement().use { sql ->
                    for (entity in listOf("album", "artist")) {
                        sql.executeQuery("SELECT unresolved FROM legacy_favorite_$entity").use { rows ->
                            assertTrue(rows.next() && rows.getBoolean(1))
                        }
                    }
                }
            }
        }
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
    fun suppliedCatalogNeverReceivesAccountTables() {
        val root = runtime()
        val external = RuntimeConfiguration(mapOf(RuntimeConfiguration.DATABASE_URL_KEY to url()))
        val supplied = RuntimeDataSourceFactory.create(external) as HikariDataSource
        root.withPools {
            root.createPersistenceGraph(supplied)
            root.createServerPersistence()
            assertSame(supplied, root.createDataSource())
            assertTrue(supplied.hasTable("MEDIA_FILE"))
            assertFalse(supplied.hasTable("LOCAL_USER"))
            assertTrue(accountPool(it).hasTable("LOCAL_USER"))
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
    fun failedMigrationClosesOnlyTheCatalogPool() {
        val root = runtime(RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY to "missing-catalog.xml")
        root.withPools {
            assertFailsWith<LiquibaseException> { root.createServerPersistence() }
            assertFalse(pools(it).single().hasTable("LOCAL_USER"))
            assertFailsWith<IllegalStateException> { root.createMediaFolderService() }
        }
    }

    private fun runtime(vararg overrides: Pair<String, String>): RuntimeCompositionRoot {
        val properties = mapOf(
            "kordinator.home" to home.toString(),
            RuntimeConfiguration.DATABASE_URL_KEY to url(),
            RuntimeConfiguration.DATABASE_MIGRATION_MYSQL_VARCHAR_LIMIT_KEY to "255",
            RuntimeConfiguration.DATABASE_MIGRATION_DEFAULT_MUSIC_FOLDER_KEY to home.resolve("music").toString(),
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

    private fun pools(lifecycle: LifecycleRegistry): List<HikariDataSource> =
        lifecycle.getShutdownItems().mapNotNull { item ->
            when (val resource = item.closeable()) {
                is HikariDataSource -> resource
                is KordinatorDatabase -> resource.dataSource
                else -> null
            }
        }

    private fun RuntimeCompositionRoot.withPools(block: (LifecycleRegistry) -> Unit) {
        val resources = lifecycleRegistry.use {
            block(it)
            pools(it)
        }
        resources.forEach { assertTrue(it.isClosed) }
    }
}
