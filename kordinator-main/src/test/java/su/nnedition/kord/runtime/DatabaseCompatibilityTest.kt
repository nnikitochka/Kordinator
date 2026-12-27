package su.nnedition.kord.runtime

import java.sql.Connection
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.hsqldb.jdbc.JDBCDataSource

class DatabaseCompatibilityTest {
    private val source = JDBCDataSource().apply {
        setUrl("jdbc:hsqldb:mem:${UUID.randomUUID()};shutdown=true")
        user = "sa"
    }

    private fun migrateCatalog() = RuntimeLiquibaseMigrator.update(RuntimeConfiguration(emptyMap()), source)

    @Test
    fun rejectsUnversionedCatalogBeforeCreatingLiquibaseTables() {
        source.connection.use { connection ->
            connection.createStatement().use { sql ->
                sql.execute("CREATE TABLE media_file(id INT PRIMARY KEY)")
                sql.execute("INSERT INTO media_file VALUES(42)")
                val error = assertFailsWith<IllegalStateException> { migrateCatalog() }
                assertTrue(error.message.orEmpty().contains("466c465"))
                sql.executeQuery("SELECT id FROM media_file").use { rows ->
                    assertTrue(rows.next())
                    assertEquals(42, rows.getInt(1))
                }
            }
            assertEquals(listOf("MEDIA_FILE"), connection.tables())
        }
    }

    @Test
    fun adoptsCompletedCatalogOnceAndPreservesItsHistory() {
        source.connection.use { connection ->
            migrateCatalog()
            connection.usePreviousCatalogMarker()
            repeat(2) { migrateCatalog() }
            connection.createStatement().use { sql ->
                sql.executeQuery("SELECT id, exectype FROM databasechangelog ORDER BY orderexecuted").use { rows ->
                    val history = buildList { while (rows.next()) add(rows.getString(1) to rows.getString(2)) }
                    assertEquals(listOf("link-existing-track-artists" to "EXECUTED", "kordinator-catalog-1" to "MARK_RAN"), history)
                }
                sql.executeQuery("SELECT COUNT(*) FROM transcoding").use { rows ->
                    rows.next()
                    assertEquals(5, rows.getInt(1))
                }
            }
        }
    }

    @Test
    fun rejectsIncompleteCatalogEvenWithFinalHistoryEntry() {
        source.connection.use { connection ->
            migrateCatalog()
            connection.usePreviousCatalogMarker()
            connection.createStatement().use { sql ->
                sql.execute("ALTER TABLE media_file DROP COLUMN release_date")
                assertFailsWith<IllegalStateException> { migrateCatalog() }
                sql.executeQuery("SELECT id FROM databasechangelog").use { rows ->
                    assertEquals(listOf("link-existing-track-artists"), buildList { while (rows.next()) add(rows.getString(1)) })
                }
            }
        }
    }

    @Test
    fun rejectsAnInterruptedMigrationEvenWithoutApplicationTables() {
        source.connection.use { connection ->
            migrateCatalog()
            connection.createStatement().use { sql ->
                sql.executeUpdate("INSERT INTO databasechangelog (id, author, filename, dateexecuted, orderexecuted, exectype) " +
                    "VALUES ('old', 'kordinator', 'liquibase/standalone/db.changelog-master.xml', CURRENT_TIMESTAMP, 2, 'EXECUTED')")
            }
            val tables = connection.tables()
            assertFailsWith<IllegalStateException> { KordinatorDatabase.migrate(source) }
            assertEquals(tables, connection.tables())
        }
    }

    @Test
    fun catalogHistoryCannotAuthorizeAnOlderAccountSchema() {
        source.connection.use { connection ->
            migrateCatalog()
            connection.createStatement().use { it.execute("CREATE TABLE local_user(id BIGINT PRIMARY KEY)") }
            val tables = connection.tables()
            assertFailsWith<IllegalStateException> { KordinatorDatabase.migrate(source) }
            assertEquals(tables, connection.tables())
        }
    }

    private fun Connection.usePreviousCatalogMarker() {
        createStatement().use { sql ->
            assertEquals(1, sql.executeUpdate(
                "UPDATE databasechangelog SET id = 'link-existing-track-artists', " +
                    "filename = 'liquibase/11.4/changelog.xml' WHERE id = 'kordinator-catalog-1'",
            ))
        }
    }

    private fun Connection.tables() = metaData.getTables(null, schema, "%", arrayOf("TABLE")).use { rows ->
        buildList { while (rows.next()) add(rows.getString("TABLE_NAME")) }.sorted()
    }
}
