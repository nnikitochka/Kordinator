package su.nnedition.kord.ktor

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.runtime.installHistoricalAccounts
import su.nnedition.kord.security.LastEnabledAdministratorException
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AuthenticationApiTest {
    @Test
    fun adminUserJsonBodyErrorsKeepEndpointSpecificInvalidRequests() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:admin_user_body_errors"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 4
        })
        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            val adminToken = auth.login("admin", "a strong password for tests")!!.token
            val userId = auth.createUser("target", "another strong password")
            testApplication {
                application { configureApiRouting(ApiContext(accounts = AccountServices(auth = auth))) }
                assertAdminUserBodyErrors(client, adminToken, userId)
            }
        }
    }

    @Test
    fun firstAccountSetupIsAvailableOnlyBeforeAnyAccount() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_first_setup;hsqldb.tx=mvcc"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 4
        })
        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            testApplication {
                application { configureApiRouting(ApiContext(accounts = AccountServices(auth = auth))) }
                val initial = client.get("/api/v1/auth/setup")
                assertEquals(HttpStatusCode.OK, initial.status)
                assertTrue(initial.bodyAsText().contains("\"setupRequired\":true"))
                assertEquals(HttpStatusCode.BadRequest, client.post("/api/v1/auth/setup") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"owner","password":"short"}""")
                }.status)
                assertEquals(HttpStatusCode.Created, client.post("/api/v1/auth/setup") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"owner","password":"secure password 123"}""")
                }.status)
                assertEquals("ADMIN", auth.users().single().role)
                assertEquals("owner", auth.users().single().username)
                assertTrue(client.get("/api/v1/auth/setup").bodyAsText().contains("\"setupRequired\":false"))
                assertEquals(HttpStatusCode.Conflict, client.post("/api/v1/auth/setup") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"other","password":"secure password 456"}""")
                }.status)
                assertEquals(1, auth.users().size)
                assertEquals(HttpStatusCode.OK, client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"owner","password":"secure password 123"}""")
                }.status)
            }
        }
    }

    @Test
    fun concurrentFirstAccountSetupCreatesOnlyOneAdministrator() {
        repeat(6) { iteration ->
            val dataSource = HikariDataSource(HikariConfig().apply {
                jdbcUrl = "jdbc:hsqldb:mem:kordinator_first_setup_concurrent_$iteration;hsqldb.tx=mvcc"
                driverClassName = "org.hsqldb.jdbc.JDBCDriver"
                username = "sa"
                password = ""
                maximumPoolSize = 4
            })
            dataSource.use {
                KordinatorDatabase.migrate(dataSource)
                val first = LocalAuthService(LocalAuthDao(dataSource))
                val second = LocalAuthService(LocalAuthDao(dataSource))
                val start = java.util.concurrent.CountDownLatch(1)
                val executor = java.util.concurrent.Executors.newFixedThreadPool(2)
                try {
                    val attempts = listOf(first to "first", second to "second").map { (auth, username) ->
                        executor.submit<String> {
                            start.await()
                            try {
                                auth.createInitialAdmin(username, "secure password 123")
                                "created"
                            } catch (_: IllegalStateException) {
                                "conflict"
                            }
                        }
                    }
                    start.countDown()
                    val results = attempts.map { it.get(30, java.util.concurrent.TimeUnit.SECONDS) }.sorted()
                    assertEquals(listOf("conflict", "created"), results)
                    assertEquals(1, first.users().size)
                    assertEquals("ADMIN", first.users().single().role)
                } finally {
                    executor.shutdownNow()
                }
            }
        }
    }

    @Test
    fun migrationClosesSetupForExistingAccounts() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_existing_accounts;hsqldb.tx=mvcc"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 4
        })
        dataSource.use {
            installHistoricalAccounts(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createUser("existing", "secure password 123")
            dataSource.connection.use { connection ->
                connection.createStatement().use { statement ->
                    statement.execute("DROP TABLE initial_setup")
                    statement.execute("DELETE FROM DATABASECHANGELOG WHERE ID = 'standalone-initial-setup-1'")
                }
            }
            KordinatorDatabase.migrate(dataSource)
            assertEquals(false, auth.requiresInitialAdmin())
            dataSource.connection.use { connection ->
                connection.createStatement().use { it.execute("DELETE FROM local_user") }
            }
            assertEquals(false, auth.requiresInitialAdmin())
            assertFailsWith<IllegalStateException> { auth.createInitialAdmin("owner", "secure password 123") }
        }
    }

    @Test
    fun deletingUserRemovesOwnedDataAndRevokesSessions() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_user_delete"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })

        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            val adminId = auth.createInitialAdmin("admin", "a strong password for tests")
            val victimId = auth.createUser("listener", "listener password for tests")
            val otherId = auth.createUser("another", "another strong password for tests")
            val victimSession = auth.login("listener", "listener password for tests")!!
            val otherSession = auth.login("another", "another strong password for tests")!!
            val adminToken = auth.login("admin", "a strong password for tests")!!.token

            val playlistId = dataSource.connection.use { connection ->
                connection.prepareStatement(
                    "INSERT INTO user_playlist (owner_id, name, created_at, updated_at) VALUES (?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                    arrayOf("id"),
                ).use { statement ->
                    statement.setLong(1, victimId)
                    statement.setString(2, "Victim playlist")
                    statement.executeUpdate()
                    statement.generatedKeys.use { keys -> keys.next(); keys.getLong(1) }
                }
            }
            dataSource.connection.use { connection ->
                connection.prepareStatement(
                    "INSERT INTO user_playlist_track (playlist_id, position, track_id) VALUES (?, 0, 12345)",
                ).use { statement ->
                    statement.setLong(1, playlistId)
                    statement.executeUpdate()
                }
                connection.prepareStatement(
                    "INSERT INTO favorite_track (user_id, track_id, created_at) VALUES (?, 12345, CURRENT_TIMESTAMP)",
                ).use { statement ->
                    statement.setLong(1, victimId)
                    statement.executeUpdate()
                }
                connection.prepareStatement(
                    "INSERT INTO favorite_album (user_id, album_id, created_at) VALUES (?, 77, CURRENT_TIMESTAMP)",
                ).use { statement ->
                    statement.setLong(1, victimId)
                    statement.executeUpdate()
                }
                connection.prepareStatement(
                    "INSERT INTO favorite_artist (user_id, artist_id, created_at) VALUES (?, 77, CURRENT_TIMESTAMP)",
                ).use { statement ->
                    statement.setLong(1, victimId)
                    statement.executeUpdate()
                }
                connection.prepareStatement("INSERT INTO local_user_library (user_id, library_id) VALUES (?, 77)").use { statement ->
                    statement.setLong(1, victimId)
                    statement.executeUpdate()
                }
                connection.prepareStatement(
                    "INSERT INTO user_play_queue (user_id, current_track_id, position_ms, updated_at) VALUES (?, 12345, 1000, CURRENT_TIMESTAMP)",
                ).use { statement ->
                    statement.setLong(1, victimId)
                    statement.executeUpdate()
                }
                connection.prepareStatement("INSERT INTO user_play_queue_track (user_id, position, track_id) VALUES (?, 0, 12345)").use { statement ->
                    statement.setLong(1, victimId)
                    statement.executeUpdate()
                }
            }

            testApplication {
                application { configureApiRouting(ApiContext(accounts = AccountServices(auth = auth))) }

                assertEquals(HttpStatusCode.Forbidden, client.delete("/api/v1/admin/users/$victimId") {
                    bearerAuth(victimSession.token)
                }.status)
                assertEquals(HttpStatusCode.Conflict, client.delete("/api/v1/admin/users/$adminId") {
                    bearerAuth(adminToken)
                }.status)
                assertEquals(HttpStatusCode.NotFound, client.delete("/api/v1/admin/users/999999") {
                    bearerAuth(adminToken)
                }.status)

                val deleted = client.delete("/api/v1/admin/users/$victimId") { bearerAuth(adminToken) }
                assertEquals(HttpStatusCode.NoContent, deleted.status)
                assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me") { bearerAuth(victimSession.token) }.status)
                assertEquals(HttpStatusCode.Unauthorized, client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"listener","password":"listener password for tests"}""")
                }.status)
                assertEquals(HttpStatusCode.OK, client.get("/api/v1/me") { bearerAuth(otherSession.token) }.status)

                dataSource.connection.use { connection ->
                    fun count(sql: String, id: Long): Long = connection.prepareStatement(sql).use { statement ->
                        statement.setLong(1, id)
                        statement.executeQuery().use { rows -> rows.next(); rows.getLong(1) }
                    }
                    assertEquals(0L, count("SELECT COUNT(*) FROM local_user WHERE id = ?", victimId))
                    assertEquals(0L, count("SELECT COUNT(*) FROM user_session WHERE user_id = ?", victimId))
                    assertEquals(0L, count("SELECT COUNT(*) FROM user_playlist WHERE owner_id = ?", victimId))
                    assertEquals(0L, count("SELECT COUNT(*) FROM user_playlist_track WHERE playlist_id = ?", playlistId))
                    assertEquals(0L, count("SELECT COUNT(*) FROM favorite_track WHERE user_id = ?", victimId))
                    assertEquals(0L, count("SELECT COUNT(*) FROM favorite_album WHERE user_id = ?", victimId))
                    assertEquals(0L, count("SELECT COUNT(*) FROM favorite_artist WHERE user_id = ?", victimId))
                    assertEquals(0L, count("SELECT COUNT(*) FROM local_user_library WHERE user_id = ?", victimId))
                    assertEquals(0L, count("SELECT COUNT(*) FROM user_play_queue WHERE user_id = ?", victimId))
                    assertEquals(0L, count("SELECT COUNT(*) FROM user_play_queue_track WHERE user_id = ?", victimId))
                    assertEquals(1L, count("SELECT COUNT(*) FROM local_user WHERE id = ?", otherId))
                }
            }

            assertFailsWith<LastEnabledAdministratorException> { auth.deleteUser(adminId) }
            assertEquals("ADMIN", auth.users().single { it.id == adminId }.role)
        }
    }

    @Test
    fun administratorsCanRenameUsersWithoutRevokingTheirSessions() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_user_rename"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })

        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            val userId = auth.createUser("listener", "listener password for tests")
            val userSession = auth.login("listener", "listener password for tests")!!
            val adminToken = auth.login("admin", "a strong password for tests")!!.token

            testApplication {
                application { configureApiRouting(ApiContext(accounts = AccountServices(auth = auth))) }

                assertEquals(HttpStatusCode.Forbidden, client.put("/api/v1/admin/users/$userId") {
                    bearerAuth(userSession.token)
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"renamed"}""")
                }.status)

                assertEquals(HttpStatusCode.Conflict, client.put("/api/v1/admin/users/$userId") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"admin"}""")
                }.status)
                assertEquals(HttpStatusCode.BadRequest, client.put("/api/v1/admin/users/$userId") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"x"}""")
                }.status)
                assertEquals(HttpStatusCode.NotFound, client.put("/api/v1/admin/users/999999") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"renamed"}""")
                }.status)

                val rename = client.put("/api/v1/admin/users/$userId") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"renamed"}""")
                }
                assertEquals(HttpStatusCode.NoContent, rename.status)
                val currentUser = client.get("/api/v1/me") { bearerAuth(userSession.token) }
                assertEquals(HttpStatusCode.OK, currentUser.status)
                assertTrue(currentUser.bodyAsText().contains("\"username\":\"renamed\""))

                val accounts = client.get("/api/v1/admin/users") { bearerAuth(adminToken) }.bodyAsText()
                assertTrue(accounts.contains("\"username\":\"renamed\""))
                assertTrue(!accounts.contains("\"username\":\"listener\""))
                assertEquals(HttpStatusCode.Unauthorized, client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"listener","password":"listener password for tests"}""")
                }.status)
                assertEquals(HttpStatusCode.OK, client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"renamed","password":"listener password for tests"}""")
                }.status)
            }
        }
    }

    @Test
    fun administratorsCanListAccountsAndChangeRolesSafely() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_user_administration"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })

        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            val adminId = auth.users().single().id
            val userId = auth.createUser("listener", "listener password for tests")
            val userSession = auth.login("listener", "listener password for tests")!!

            testApplication {
                application { configureApiRouting(ApiContext(accounts = AccountServices(auth = auth))) }

                val adminLogin = client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"admin","password":"a strong password for tests"}""")
                }
                val adminToken = extractToken(adminLogin.bodyAsText())

                assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/admin/users") { bearerAuth(userSession.token) }.status)
                assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/admin/users/$userId") { bearerAuth(userSession.token) }.status)
                assertEquals(HttpStatusCode.Forbidden, client.put("/api/v1/admin/users/$userId/role") {
                    bearerAuth(userSession.token)
                    contentType(ContentType.Application.Json)
                    setBody("""{"role":"ADMIN"}""")
                }.status)

                val accounts = client.get("/api/v1/admin/users") { bearerAuth(adminToken) }
                assertEquals(HttpStatusCode.OK, accounts.status)
                assertTrue(accounts.bodyAsText().contains("\"username\":\"listener\",\"role\":\"USER\",\"enabled\":true"))
                assertTrue(!accounts.bodyAsText().contains("password"))
                val details = client.get("/api/v1/admin/users/$userId") { bearerAuth(adminToken) }
                assertEquals(HttpStatusCode.OK, details.status)
                assertTrue(details.bodyAsText().contains("\"username\":\"listener\""))
                assertTrue(details.bodyAsText().contains("\"libraryIds\":[]"))
                assertTrue(!details.bodyAsText().contains("password"))
                assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/admin/users/999999") { bearerAuth(adminToken) }.status)

                assertEquals(HttpStatusCode.Conflict, client.put("/api/v1/admin/users/$adminId/role") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"role":"USER"}""")
                }.status)
                assertEquals(HttpStatusCode.BadRequest, client.put("/api/v1/admin/users/$userId/role") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"role":"OWNER"}""")
                }.status)

                assertEquals(HttpStatusCode.NoContent, client.put("/api/v1/admin/users/$userId/role") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"role":"ADMIN"}""")
                }.status)
                assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me") { bearerAuth(userSession.token) }.status)

                val promotedLogin = client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"listener","password":"listener password for tests"}""")
                }
                val promotedToken = extractToken(promotedLogin.bodyAsText())
                assertEquals(HttpStatusCode.OK, client.get("/api/v1/admin/users") { bearerAuth(promotedToken) }.status)

                assertEquals(HttpStatusCode.NoContent, client.put("/api/v1/admin/users/$adminId/role") {
                    bearerAuth(promotedToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"role":"USER"}""")
                }.status)
                assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me") { bearerAuth(adminToken) }.status)
                assertFailsWith<LastEnabledAdministratorException> { auth.setUserRole(userId, "USER") }
                assertEquals("ADMIN", auth.users().single { it.id == userId }.role)
            }
        }
    }

    @Test
    fun loginCreatesBearerSessionWhichCanBeReadAndRevoked() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_http_auth"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })

        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            val userId = auth.createUser("listener", "listener password for tests")
            val userSession = auth.login("listener", "listener password for tests")!!
            assertFailsWith<IllegalStateException> {
                auth.createInitialAdmin("second-admin", "another strong password")
            }

            testApplication {
                application { configureApiRouting(ApiContext(accounts = AccountServices(auth = auth))) }

                assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me").status)
                assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me?token=not-a-session").status)
                val unknownUser = client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"missing","password":"a strong password for tests"}""")
                }
                val wrongPassword = client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"admin","password":"an incorrect password"}""")
                }
                assertEquals(HttpStatusCode.Unauthorized, unknownUser.status)
                assertEquals(unknownUser.bodyAsText(), wrongPassword.bodyAsText())

                val login = client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"admin","password":"a strong password for tests"}""")
                }
                assertEquals(HttpStatusCode.OK, login.status)
                val token = extractToken(login.bodyAsText())
                assertEquals(43, token.length)
                dataSource.connection.use { connection ->
                    connection.prepareStatement("SELECT token_hash FROM user_session").use { statement ->
                        statement.executeQuery().use { rows ->
                            assertTrue(rows.next())
                            assertEquals(64, rows.getString(1).length)
                            assertNotEquals(token, rows.getString(1))
                        }
                    }
                }

                val me = client.get("/api/v1/me") { bearerAuth(token) }
                assertEquals(HttpStatusCode.OK, me.status)
                assertTrue(me.bodyAsText().contains("\"username\":\"admin\""))
                assertTrue(me.bodyAsText().contains("\"role\":\"ADMIN\""))

                val logout = client.post("/api/v1/auth/logout") { bearerAuth(token) }
                assertEquals(HttpStatusCode.NoContent, logout.status)
                assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me") { bearerAuth(token) }.status)

                val secondLogin = client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"admin","password":"a strong password for tests"}""")
                }
                val secondToken = extractToken(secondLogin.bodyAsText())
                val changePassword = client.put("/api/v1/me/password") {
                    bearerAuth(secondToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"currentPassword":"a strong password for tests","newPassword":"an even stronger replacement password"}""")
                }
                assertEquals(HttpStatusCode.NoContent, changePassword.status)
                assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me") { bearerAuth(secondToken) }.status)
                assertEquals(HttpStatusCode.Unauthorized, client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"admin","password":"a strong password for tests"}""")
                }.status)

                val reauthenticated = client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"admin","password":"an even stronger replacement password"}""")
                }
                assertEquals(HttpStatusCode.OK, reauthenticated.status)
                val adminToken = extractToken(reauthenticated.bodyAsText())

                val deniedAdminOperation = client.post("/api/v1/admin/users") {
                    bearerAuth(userSession.token)
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"other","password":"another strong password"}""")
                }
                assertEquals(HttpStatusCode.Forbidden, deniedAdminOperation.status)
                assertEquals(HttpStatusCode.Forbidden, client.put("/api/v1/admin/users/$userId/password") {
                    bearerAuth(userSession.token)
                    contentType(ContentType.Application.Json)
                    setBody("""{"password":"replacement password for tests"}""")
                }.status)
                val created = client.post("/api/v1/admin/users") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"newuser","password":"another strong password"}""")
                }
                assertEquals(HttpStatusCode.Created, created.status)
                val newUserId = auth.users().single { it.username == "newuser" }.id
                val newUserToken = extractToken(client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"newuser","password":"another strong password"}""")
                }.bodyAsText())
                assertEquals(HttpStatusCode.NoContent, client.put("/api/v1/admin/users/$newUserId/password") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"password":"replacement password for tests"}""")
                }.status)
                assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me") { bearerAuth(newUserToken) }.status)
                assertEquals(HttpStatusCode.OK, client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"newuser","password":"replacement password for tests"}""")
                }.status)

                assertEquals(HttpStatusCode.OK, client.get("/api/v1/me") { bearerAuth(userSession.token) }.status)
                val disabled = client.put("/api/v1/admin/users/$userId/enabled") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"enabled":false}""")
                }
                assertEquals(HttpStatusCode.NoContent, disabled.status)
                assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me") { bearerAuth(userSession.token) }.status)
                assertEquals(HttpStatusCode.Unauthorized, client.post("/api/v1/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"listener","password":"listener password for tests"}""")
                }.status)
            }
        }
    }

    @Test
    fun expiredSessionIsRejectedAfterItsExpiry() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_expiring_auth"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 1
        })

        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val now = Instant.parse("2026-01-01T00:00:00Z")
            val auth = LocalAuthService(LocalAuthDao(dataSource), Clock.fixed(now, Clock.systemUTC().zone), Duration.ofSeconds(30))
            auth.createInitialAdmin("admin", "a strong password for tests")
            val session = auth.login("admin", "a strong password for tests")!!
            val afterExpiry = LocalAuthService(
                LocalAuthDao(dataSource),
                Clock.fixed(now.plusSeconds(31), Clock.systemUTC().zone),
                Duration.ofSeconds(30),
            )

            assertEquals(null, afterExpiry.authenticate(session.token))
        }
    }

    private fun extractToken(json: String): String = Regex("\"accessToken\":\"([^\"]+)\"")
        .find(json)!!.groupValues[1]
    private suspend fun assertAdminUserBodyErrors(client: io.ktor.client.HttpClient, adminToken: String, userId: Long) {
        val endpoints = listOf(
            Triple("POST", "/api/v1/admin/users", "Expected username, password and optional role"),
            Triple("PUT", "/api/v1/admin/users/$userId", "Expected username"),
            Triple("PUT", "/api/v1/admin/users/$userId/role", "Expected role"),
            Triple("PUT", "/api/v1/admin/users/$userId/enabled", "Expected enabled"),
            Triple("PUT", "/api/v1/admin/users/$userId/password", "Expected password"),
            Triple("PUT", "/api/v1/admin/users/$userId/email", "Expected email or null"),
            Triple("PUT", "/api/v1/admin/users/$userId/libraries", "Expected a libraryIds array"),
        )
        for ((method, path, expectedMessage) in endpoints) {
            val response = if (method == "POST") {
                client.post(path) {
                    bearerAuth(adminToken)
                    contentType(ContentType.Text.Plain)
                    setBody("not json")
                }
            } else {
                client.put(path) {
                    bearerAuth(adminToken)
                    contentType(ContentType.Text.Plain)
                    setBody("not json")
                }
            }
            assertEquals(HttpStatusCode.BadRequest, response.status, path)
            val body = response.bodyAsText()
            assertTrue(body.contains("\"code\":\"invalid_request\""), "$path: $body")
            assertTrue(body.contains(expectedMessage), "$path: $body")
        }
        val unauthorized = client.post("/api/v1/admin/users") {
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(HttpStatusCode.Unauthorized, unauthorized.status)
    }
}
