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
import su.nnedition.kord.service.PathWatcherService
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import kotlin.test.Test
import kotlin.test.assertEquals

class KtorPathWatchersTest {
    @Test
    fun adminCanReadPathWatchers() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_path_watchers"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })
        val watchers = PathWatcherService()
        try {
            dataSource.use {
                KordinatorDatabase.migrate(dataSource)
                val auth = LocalAuthService(LocalAuthDao(dataSource))
                auth.createInitialAdmin("admin", "a strong password for tests")
                auth.createUser("listener", "listener password for tests")
                val adminToken = auth.login("admin", "a strong password for tests")!!.token
                val listenerToken = auth.login("listener", "listener password for tests")!!.token

                testApplication {
                    application {
                        val api = ApiContext(
                            accounts = AccountServices(auth = auth),
                            admin = AdminServices(pathWatcher = watchers),
                        )
                        configureApiRouting(api)
                    }

                    val response = client.get("/api/v1/admin/path-watchers") { bearerAuth(adminToken) }
                    assertEquals(HttpStatusCode.OK, response.status)
                    assertEquals("[]", response.bodyAsText())
                    assertEquals(
                        HttpStatusCode.Forbidden,
                        client.get("/api/v1/admin/path-watchers") { bearerAuth(listenerToken) }.status,
                    )
                }
            }
        } finally {
            watchers.close()
        }
    }
}
