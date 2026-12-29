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
                    assertEquals(
                        listOf(
                            "link-existing-track-artists" to "EXECUTED",
                            "retire-catalog-tables" to "EXECUTED",
                            "retire-catalog-preferences" to "EXECUTED",
                            "retire-catalog-access" to "EXECUTED",
                            "retire-catalog-players" to "EXECUTED",
                            "kordinator-catalog-5" to "MARK_RAN",
                        ),
                        history,
                    )
                }
                sql.executeQuery("SELECT COUNT(*) FROM transcoding").use { rows ->
                    rows.next()
                    assertEquals(5, rows.getInt(1))
                }
            }
        }
    }

    @Test
    fun upgradesPopulatedFirstBaselineWithoutDroppingCurrentData() {
        source.connection.use { connection ->
            migrateCatalog()
            KordinatorDatabase.migrate(source)
            val retired = listOf(
                "playlist", "play_queue", "share", "bookmark", "sonoslink", "user_settings", "user_credentials",
                "playlist_user", "playlist_file", "play_queue_file", "share_file",
            )
            val fresh = connection.tables()
            assertTrue(retired.none { it.uppercase() in fresh })
            connection.createStatement().use { sql ->
                sql.executeUpdate("UPDATE databasechangelog SET id = 'kordinator-catalog-1' WHERE id = 'kordinator-catalog-5'")
                sql.executeUpdate("INSERT INTO local_user(id, username, password_hash, role) VALUES(21, 'listener', 'test', 'USER')")
                sql.executeUpdate("INSERT INTO favorite_track(user_id, track_id, created_at) VALUES(21, 42, CURRENT_TIMESTAMP)")
                for (table in retired) {
                    val parent = when (table) {
                        "playlist_file", "playlist_user" -> "playlist"
                        "play_queue_file" -> "play_queue"
                        "share_file" -> "share"
                        else -> null
                    }
                    val reference = parent?.let { " REFERENCES $it(id)" }.orEmpty()
                    sql.execute("CREATE TABLE $table(id INTEGER PRIMARY KEY$reference)")
                    sql.executeUpdate("INSERT INTO $table VALUES (1)")
                }
            }
            repeat(2) { migrateCatalog() }
            assertEquals(fresh, connection.tables())
            connection.createStatement().use { sql ->
                sql.executeQuery("SELECT track_id FROM favorite_track WHERE user_id = 21").use { rows ->
                    assertTrue(rows.next())
                    assertEquals(42, rows.getInt(1))
                }
            }
        }
    }

    @Test
    fun upgradesSecondBaselineAndKeepsAccountPreferences() {
        source.connection.use { connection ->
            migrateCatalog()
            KordinatorDatabase.migrate(source)
            val fresh = connection.tables()
            val retired = listOf("starred_media_file", "starred_album", "starred_artist", "user_rating")
            assertTrue(retired.none { it.uppercase() in fresh })
            connection.createStatement().use { sql ->
                sql.executeUpdate("UPDATE databasechangelog SET id = 'kordinator-catalog-2' WHERE id = 'kordinator-catalog-5'")
                for (table in retired) {
                    sql.execute("CREATE TABLE $table(id INTEGER PRIMARY KEY)")
                    sql.executeUpdate("INSERT INTO $table VALUES (1)")
                }
                sql.executeUpdate("INSERT INTO local_user(id, username, password_hash, role) VALUES(21, 'listener', 'test', 'USER')")
                for (entity in listOf("track", "album", "artist")) {
                    sql.executeUpdate("INSERT INTO favorite_$entity VALUES(21, 42, CURRENT_TIMESTAMP)")
                }
                for (entity in listOf("track", "album")) {
                    sql.executeUpdate("INSERT INTO ${entity}_rating VALUES(21, 42, 5, CURRENT_TIMESTAMP)")
                }
                repeat(2) { migrateCatalog() }
                assertEquals(fresh, connection.tables())
                sql.executeQuery("SELECT id FROM databasechangelog WHERE id LIKE 'retire-%' ORDER BY orderexecuted").use { rows ->
                    assertEquals(listOf("retire-catalog-preferences", "retire-catalog-access", "retire-catalog-players"), buildList { while (rows.next()) add(rows.getString(1)) })
                }
                for (entity in listOf("track", "album", "artist")) {
                    sql.executeQuery("SELECT ${entity}_id FROM favorite_$entity WHERE user_id = 21").use { rows ->
                        assertTrue(rows.next())
                        assertEquals(42, rows.getInt(1))
                    }
                }
                for (entity in listOf("track", "album")) {
                    sql.executeQuery("SELECT rating FROM ${entity}_rating WHERE user_id = 21 AND ${entity}_id = 42").use { rows ->
                        assertTrue(rows.next())
                        assertEquals(5, rows.getInt(1))
                    }
                }
            }
        }
    }

    @Test
    fun upgradesThirdBaselineWithoutGrantingLegacyLibraryAccess() {
        source.connection.use { connection ->
            migrateCatalog()
            KordinatorDatabase.migrate(source)
            val fresh = connection.tables()
            assertTrue(fresh.none { it in setOf("USERS", "CUSTOM_AVATAR", "MUSIC_FOLDER_USER") })
            connection.createStatement().use { sql ->
                sql.executeUpdate("UPDATE databasechangelog SET id = 'kordinator-catalog-3' WHERE id = 'kordinator-catalog-5'")
                sql.execute("CREATE TABLE users(username VARCHAR(64) PRIMARY KEY)")
                sql.execute("CREATE TABLE music_folder_user(username VARCHAR(64) REFERENCES users(username), music_folder_id INT)")
                sql.execute("CREATE TABLE custom_avatar(username VARCHAR(64) REFERENCES users(username))")
                sql.execute("CREATE TABLE kordinator_api_session(token_hash VARCHAR(64) PRIMARY KEY, " +
                    "username VARCHAR(64) NOT NULL, CONSTRAINT kas_user_fk FOREIGN KEY(username) REFERENCES users(username))")
                sql.executeUpdate("INSERT INTO users VALUES('listener')")
                sql.executeUpdate("INSERT INTO music_folder_user VALUES('listener', 99)")
                sql.executeUpdate("INSERT INTO custom_avatar VALUES('listener')")
                sql.executeUpdate("INSERT INTO kordinator_api_session VALUES('old-session', 'listener')")
                sql.executeUpdate("INSERT INTO local_user(id, username, password_hash, role) VALUES(21, 'listener', 'test', 'USER')")
                sql.executeUpdate("INSERT INTO local_user_library(user_id, library_id) VALUES(21, 42)")
                repeat(2) { migrateCatalog() }
                assertEquals(fresh, connection.tables())
                sql.executeQuery("SELECT library_id FROM local_user_library WHERE user_id = 21").use { rows ->
                    assertEquals(listOf(42), buildList { while (rows.next()) add(rows.getInt(1)) })
                }
                sql.executeQuery("SELECT id FROM databasechangelog WHERE id LIKE 'retire-%' ORDER BY orderexecuted").use { rows ->
                    assertEquals(listOf("retire-catalog-access", "retire-catalog-players"), buildList { while (rows.next()) add(rows.getString(1)) })
                }
            }
        }
    }

    @Test
    fun retiresOnlyLegacyPlayersFromFourthBaseline() {
        source.connection.use { connection ->
            migrateCatalog()
            val fresh = connection.tables()
            connection.createStatement().use { sql ->
                sql.executeUpdate("UPDATE databasechangelog SET id = 'kordinator-catalog-4' WHERE id = 'kordinator-catalog-5'")
                sql.execute("CREATE TABLE player(id INTEGER PRIMARY KEY)")
                sql.execute("CREATE TABLE player_transcoding(player_id INT REFERENCES player(id))")
                sql.executeUpdate("INSERT INTO player VALUES(7)")
                sql.executeUpdate("INSERT INTO player_transcoding VALUES(7)")
                repeat(2) { migrateCatalog() }
                assertEquals(fresh, connection.tables())
                sql.executeQuery("SELECT COUNT(*) FROM transcoding").use { rows ->
                    assertTrue(rows.next())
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
                    "filename = 'liquibase/11.4/changelog.xml' WHERE id = 'kordinator-catalog-5'",
            ))
        }
    }

    private fun Connection.tables() = metaData.getTables(null, schema, "%", arrayOf("TABLE")).use { rows ->
        buildList { while (rows.next()) add(rows.getString("TABLE_NAME")) }.sorted()
    }
}
