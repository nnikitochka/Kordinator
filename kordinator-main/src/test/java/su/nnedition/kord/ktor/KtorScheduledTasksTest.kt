package su.nnedition.kord.ktor

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.TaskSchedulingService
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KtorScheduledTasksTest {
    @Test
    fun adminCanReadScheduledTasks() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_scheduled_tasks"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })
        val scheduler = TaskSchedulingService(1)
        try {
            dataSource.use {
                KordinatorDatabase.migrate(dataSource)
                val auth = LocalAuthService(LocalAuthDao(dataSource))
                auth.createInitialAdmin("admin", "a strong password for tests")
                auth.createUser("listener", "listener password for tests")
                val adminToken = auth.login("admin", "a strong password for tests")!!.token
                val listenerToken = auth.login("listener", "listener password for tests")!!.token
                scheduler.scheduleOnce("test-task", Runnable {}, Instant.now().plusSeconds(60), true)

                testApplication {
                    application {
                        val api = ApiContext(
                            accounts = AccountServices(auth = auth),
                            admin = AdminServices(scheduler = scheduler),
                        )
                        configureApiRouting(api)
                    }

                    val response = client.get("/api/v1/admin/scheduled-tasks") { bearerAuth(adminToken) }
                    assertEquals(HttpStatusCode.OK, response.status)
                    assertTrue(response.bodyAsText().contains("\"name\":\"test-task\""))
                    assertEquals(
                        HttpStatusCode.Forbidden,
                        client.get("/api/v1/admin/scheduled-tasks") { bearerAuth(listenerToken) }.status,
                    )
                }
            }
        } finally {
            scheduler.close()
        }
    }
}
