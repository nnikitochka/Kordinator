package su.nnedition.kord.runtime

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.util.FileUtils

class HsqlStartupTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun refusesOldDatabaseBeforeOpeningOrRewritingFiles() {
        val original = Path.of(requireNotNull(javaClass.getResource("/db/pre-liquibase/db")).toURI())
        val copy = home.resolve("db")
        FileUtils.copyRecursively(original, copy)
        val root = RuntimeCompositionRoot(configuration("jdbc:hsqldb:file:${copy.resolve("libresonic")};shutdown=true"))

        root.lifecycleRegistry.use {
            val failure = assertFailsWith<IllegalStateException> { root.createDataSource() }
            assertTrue(failure.message.orEmpty().contains("1.8.0"))
            assertTrue(it.getShutdownItems().isEmpty())
        }
        assertFalse(Files.exists(home.resolve("backups")))
        val files = Files.list(original).use { it.toList() }
        assertEquals(files.size, Files.list(copy).use { it.toList().size })
        files.forEach { assertEquals(-1L, Files.mismatch(it, copy.resolve(it.fileName))) }
    }

    @Test
    fun checksTheEffectiveCatalogUrlAndTheSeparateAccountUrl() {
        val path = home.resolve("неизвестная база")
        val metadata = Files.writeString(Path.of("$path.properties"), "version=unknown\n")
        val url = "jdbc:hsqldb:file:$path"
        val catalog = RuntimeConfiguration(mapOf(
            RuntimeConfiguration.DATABASE_URL_KEY to "jdbc:hsqldb:mem:unused",
            RuntimeConfiguration.DATABASE_HIKARI_PREFIX + "jdbc-url" to url,
        ))

        assertFailsWith<IllegalStateException> { RuntimeDataSourceFactory.create(catalog) }
        assertFailsWith<IllegalStateException> { KordinatorDatabase.connect(configuration(url)) }
        assertEquals(listOf(metadata), Files.list(home).use { it.toList() })
        assertEquals("version=unknown\n", Files.readString(metadata))
    }

    @Test
    fun reopensCurrentDatabaseWithoutReapplyingSchemaChangesOrMakingBackups() {
        repeat(2) {
            val root = RuntimeCompositionRoot(RuntimeConfiguration(mapOf("kordinator.home" to home.toString())))
            root.lifecycleRegistry.use {
                val catalog = root.createPersistenceGraph()
                catalog.dataSource.connection.use { connection ->
                    connection.metaData.getColumns(null, "PUBLIC", "MEDIA_FILE", "ARTIST_NAMES").use { columns ->
                        assertTrue(columns.next())
                    }
                }
                val count = catalog.jdbcHelper.queryForList(
                    "SELECT COUNT(*) FROM databasechangelog WHERE id = ?", Int::class.javaObjectType, "persist-track-artist-values",
                )
                assertEquals(listOf(1), count)
            }
        }
        assertFalse(Files.exists(home.resolve("backups")))
    }

    private fun configuration(url: String) = RuntimeConfiguration(mapOf(
        "kordinator.home" to home.toString(),
        RuntimeConfiguration.DATABASE_URL_KEY to url,
    ))
}
