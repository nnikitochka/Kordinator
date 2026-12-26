package su.nnedition.kord.ktor

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.security.PasswordRecoveryEmailSender
import su.nnedition.kord.security.PasswordRecoveryService
import su.nnedition.kord.runtime.KordinatorDatabase
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KtorPasswordRecoveryTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun authJsonEndpointsRejectInvalidBodiesConsistently() {
        HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_auth_invalid_json_${home.fileName}"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        }).use { dataSource ->
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            val recovery = PasswordRecoveryService(auth, PasswordRecoveryEmailSender { _, _, _ -> })

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth, passwordRecovery = recovery),
                    )
                    configureApiRouting(api)
                }

                val endpoints = listOf(
                    Triple("/api/v1/auth/setup", """{"username":"admin","password":"a strong password"}""", """{"username":123,"password":"a strong password"}"""),
                    Triple("/api/v1/auth/login", """{"username":"admin","password":"a strong password"}""", """{"username":123,"password":"a strong password"}"""),
                    Triple("/api/v1/auth/password-recovery", """{"email":"admin@example.com"}""", """{"email":123}"""),
                    Triple("/api/v1/auth/password-recovery/reset", """{"token":"invalid","newPassword":"a strong password"}""", """{"token":123,"newPassword":"a strong password"}"""),
                )
                for ((path, validBody, invalidTypeBody) in endpoints) {
                    val malformedJson = client.assertInvalidAuthRequest(path, "{", ContentType.Application.Json)
                    val invalidFieldType = client.assertInvalidAuthRequest(
                        path,
                        invalidTypeBody,
                        ContentType.Application.Json,
                    )
                    val missingContentType = client.assertInvalidAuthRequest(path, validBody, null)
                    val nonJsonContentType = client.assertInvalidAuthRequest(path, validBody, ContentType.Text.Plain)

                    for (response in listOf(malformedJson, invalidFieldType, missingContentType, nonJsonContentType)) {
                        assertEquals(400, response.first)
                        assertTrue(response.second.contains("\"invalid_request\""), response.second)
                    }
                }
            }
        }
    }

    @Test
    fun passwordRecoveryUsesNeutralResponsesOneTimeTokensAndRevokesSessions() {
        HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_recovery_${home.fileName}"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        }).use { dataSource ->
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            val userId = auth.createUser("listener", "listener password for tests")
            val adminToken = auth.login("admin", "a strong password for tests")!!.token
            val activeUserToken = auth.login("listener", "listener password for tests")!!.token
            val deliveredToken = AtomicReference<String?>()
            val deliveredTo = AtomicReference<String?>()
            val emailSender = PasswordRecoveryEmailSender { recipient, _, body ->
                deliveredTo.set(recipient)
                deliveredToken.set(Regex("[A-Za-z0-9_-]{40,}").find(body)?.value)
            }
            val recovery = PasswordRecoveryService(auth, emailSender)
            val mapper = jacksonObjectMapper()

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth, passwordRecovery = recovery),
                    )
                    configureApiRouting(api)
                }

                val setEmail = client.put("/api/v1/admin/users/$userId/email") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"email":" Listener@Example.com "}""")
                }
                assertEquals(204, setEmail.status.value)
                val userResponse = mapper.readTree(client.get("/api/v1/admin/users/$userId") {
                    bearerAuth(adminToken)
                }.bodyAsText())
                assertEquals("listener@example.com", userResponse.get("user").get("email").asText())

                val unknown = client.post("/api/v1/auth/password-recovery") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"email":"missing@example.com"}""")
                }
                val known = client.post("/api/v1/auth/password-recovery") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"email":"LISTENER@example.com"}""")
                }
                assertEquals(202, unknown.status.value)
                assertEquals(202, known.status.value)
                assertEquals(unknown.bodyAsText(), known.bodyAsText())
                val token = withTimeout(5_000) {
                    while (deliveredToken.get() == null) delay(10)
                    assertNotNull(deliveredToken.get())
                }
                assertEquals("listener@example.com", deliveredTo.get())

                val storedHash = dataSource.connection.use { connection ->
                    connection.prepareStatement("SELECT token_hash FROM password_recovery_token WHERE user_id = ?").use { statement ->
                        statement.setLong(1, userId)
                        statement.executeQuery().use { rows -> assertTrue(rows.next()); rows.getString(1) }
                    }
                }
                assertFalse(storedHash == token)
                assertEquals(64, storedHash.length)

                val reset = client.post("/api/v1/auth/password-recovery/reset") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"token":"$token","newPassword":"a new strong password"}""")
                }
                assertEquals(204, reset.status.value)
                assertNull(auth.authenticate(activeUserToken))
                assertNotNull(auth.login("listener", "a new strong password"))
                assertEquals(400, client.post("/api/v1/auth/password-recovery/reset") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"token":"$token","newPassword":"another strong password"}""")
                }.status.value)
            }
        }
    }

    private suspend fun HttpClient.assertInvalidAuthRequest(
        path: String,
        body: String,
        requestContentType: ContentType?,
    ): Pair<Int, String> {
        val response = post(path) {
            setBody(body)
            if (requestContentType == null) headers.remove(HttpHeaders.ContentType) else contentType(requestContentType)
        }
        return response.status.value to response.bodyAsText()
    }
}
