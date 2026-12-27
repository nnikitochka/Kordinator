package su.nnedition.kord.runtime

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.security.LocalAuthService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class KordinatorDatabaseTest {
    @Test
    fun migratesLocalUsersAndSessionsWithoutSpring() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_auth_schema"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 1
        })

        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            KordinatorDatabase.migrate(dataSource)

            dataSource.connection.use { connection ->
                connection.prepareStatement("SELECT COUNT(*) FROM local_user").use { statement ->
                    statement.executeQuery().use { rows ->
                        assertNotNull(rows)
                        rows.next()
                        assertEquals(0, rows.getInt(1))
                    }
                }
                connection.prepareStatement("SELECT COUNT(*) FROM user_session").use { statement ->
                    statement.executeQuery().use { rows ->
                        assertNotNull(rows)
                        rows.next()
                        assertEquals(0, rows.getInt(1))
                    }
                }
            }
        }
    }

    @Test
    fun adoptsCompletedAccountSchemaWithExistingUsersAndSessions() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_acl_upgrade"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })

        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            val userId = auth.createInitialAdmin("existing-admin", "a strong password for tests")
            val token = auth.login("existing-admin", "a strong password for tests")!!.token

            dataSource.connection.use { connection ->
                connection.createStatement().use { sql ->
                    assertEquals(1, sql.executeUpdate(
                        "UPDATE databasechangelog SET id = 'artist-favorites-by-id', " +
                            "filename = 'liquibase/standalone/db.changelog-master.xml' WHERE id = 'kordinator-accounts-1'",
                    ))
                }
            }

            KordinatorDatabase.migrate(dataSource)
            KordinatorDatabase.migrate(dataSource)
            dataSource.connection.use { connection ->
                connection.createStatement().use { statement ->
                    statement.executeQuery("SELECT exectype FROM databasechangelog WHERE id = 'kordinator-accounts-1'").use { rows ->
                        assertTrue(rows.next())
                        assertEquals("MARK_RAN", rows.getString(1))
                    }
                }
            }

            assertEquals("existing-admin", auth.authenticate(token)?.username)
            assertTrue(auth.setAllowedLibraries(userId, setOf(17L, 23L)))
            assertEquals(setOf(17L, 23L), auth.authenticate(token)?.allowedLibraryIds)
            dataSource.connection.use { connection ->
                connection.prepareStatement("SELECT COUNT(*) FROM user_session").use { statement ->
                    statement.executeQuery().use { rows -> rows.next(); assertEquals(1, rows.getInt(1)) }
                }
            }
        }
    }
}
