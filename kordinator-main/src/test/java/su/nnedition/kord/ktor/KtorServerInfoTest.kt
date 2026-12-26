package su.nnedition.kord.ktor

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.ServerInfoService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.VersionService
import org.mockito.Mockito
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import su.nnedition.kord.api.services.MonitoringServices
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KtorServerInfoTest {
    @Test
    fun adminCanReadServerInfoLogAndDisableGettingStarted() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_server_info"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })
        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            auth.createUser("listener", "listener password for tests")
            val adminToken = auth.login("admin", "a strong password for tests")!!.token
            val listenerToken = auth.login("listener", "listener password for tests")!!.token
            val settings = Mockito.mock(SettingsService::class.java)
            Mockito.`when`(settings.getBrand()).thenReturn("Kordinator")
            Mockito.`when`(settings.getLogFile()).thenReturn("/tmp/kordinator-test-log-does-not-exist")
            Mockito.`when`(settings.isGettingStartedEnabled()).thenReturn(true)
            val versions = Mockito.mock(VersionService::class.java)
            val serverInfo = ServerInfoService(versions, settings)

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        admin = AdminServices(settings = settings),
                        monitoring = MonitoringServices(serverInfo = serverInfo),
                    )
                    configureApiRouting(api)
                }

                assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/admin/server-info") { bearerAuth(listenerToken) }.status)
                val info = client.get("/api/v1/admin/server-info") { bearerAuth(adminToken) }
                assertEquals(HttpStatusCode.OK, info.status)
                assertEquals("no-store", info.headers["Cache-Control"])
                assertTrue(info.bodyAsText().contains("Kordinator"))
                assertEquals(HttpStatusCode.OK, client.get("/api/v1/admin/server-log") { bearerAuth(adminToken) }.status)
                assertTrue(client.get("/api/v1/admin/getting-started") { bearerAuth(adminToken) }.bodyAsText().contains("\"enabled\":true"))
                assertEquals(HttpStatusCode.NoContent, client.delete("/api/v1/admin/getting-started") { bearerAuth(adminToken) }.status)
                Mockito.verify(settings).save()
            }
        }
    }
}
