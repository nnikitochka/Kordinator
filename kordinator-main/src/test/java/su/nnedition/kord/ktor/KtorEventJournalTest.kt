package su.nnedition.kord.ktor

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.contentType
import io.ktor.client.statement.bodyAsText
import io.ktor.server.testing.testApplication
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AuditServices
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.dao.audit.TransactionalAuditRecorder
import su.nnedition.kord.audit.AuditResult
import su.nnedition.kord.audit.InitiatorType
import su.nnedition.kord.dao.audit.AuditEventDao
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import java.sql.SQLException
import io.ktor.http.HttpStatusCode
import io.ktor.http.ContentType

class KtorEventJournalTest {
    @Test
    fun roleChangeRollsBackWhenTransactionalJournalAppendFails() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:event_journal_atomic"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })
        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val failingRecorder = TransactionalAuditRecorder { _, _ -> throw SQLException("journal insert failed") }
            val auth = LocalAuthService(LocalAuthDao(dataSource, failingRecorder))
            auth.createInitialAdmin("admin", "a strong password for tests")
            val userId = auth.createUser("listener", "listener password for tests")
            assertFailsWith<SQLException> {
                auth.setUserRole(
                    userId,
                    "ADMIN",
                    AuditEvent(
                        category = "user", action = "role_changed", initiatorType = InitiatorType.USER,
                        initiatorId = "1", initiatorName = "admin", targetType = "user",
                        targetId = userId.toString(), result = AuditResult.SUCCESS,
                    ),
                )
            }
            assertEquals("USER", auth.users().single { it.id == userId }.role)
        }
    }

    @Test
    fun journalIsAdminOnlyAndUsesStableNewestFirstCursorPagination() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:event_journal_api"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 3
        })
        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            auth.createUser("listener", "listener password for tests")
            val adminToken = auth.login("admin", "a strong password for tests")!!.token
            val userToken = auth.login("listener", "listener password for tests")!!.token
            val store = AuditEventDao(dataSource)
            val base = Instant.parse("2026-01-01T00:00:00Z")
            repeat(3) { index -> store.record(AuditEvent(
                category = "settings", action = "update-$index", initiatorType = InitiatorType.USER,
                initiatorId = "listener", targetType = "setting", targetId = "setting-$index",
                result = AuditResult.SUCCESS, details = mapOf("index" to index.toString()), occurredAt = base.plusSeconds(index.toLong()),
            )) }
            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        audit = AuditServices(recorder = store),
                    )
                    configureApiRouting(api)
                }
                assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/admin/event-journal") { bearerAuth(userToken) }.status)
                val first = client.get("/api/v1/admin/event-journal?limit=2") { bearerAuth(adminToken) }
                assertEquals(HttpStatusCode.OK, first.status)
                val body = first.bodyAsText()
                assertTrue(body.indexOf("update-2") < body.indexOf("update-1"))
                assertTrue(body.contains("nextCursor"))
                val cursor = Regex("\\\"nextCursor\\\":\\\"([^\\\"]+)\\\"").find(body)!!.groupValues[1]
                val second = client.get("/api/v1/admin/event-journal?limit=2&cursor=$cursor") { bearerAuth(adminToken) }
                assertTrue(second.bodyAsText().contains("update-0"))
                assertEquals(HttpStatusCode.BadRequest, client.get("/api/v1/admin/event-journal?cursor=bad") { bearerAuth(adminToken) }.status)
                val create = client.post("/api/v1/admin/users") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"captured-user","password":"a sufficiently strong password"}""")
                }
                assertEquals(HttpStatusCode.Created, create.status)
                val captured = client.get("/api/v1/admin/event-journal?category=user&limit=20") { bearerAuth(adminToken) }.bodyAsText()
                assertTrue(captured.contains("created"))
                assertTrue(captured.contains("captured-user"))
            }
        }
    }
}
