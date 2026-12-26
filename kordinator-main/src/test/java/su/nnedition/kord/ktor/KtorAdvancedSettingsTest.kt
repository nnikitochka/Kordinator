package su.nnedition.kord.ktor

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.SettingsService
import org.mockito.Mockito
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KtorAdvancedSettingsTest {
    @Test
    fun advancedSettingsAreAdminOnlyAndNeverReturnSecrets() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_advanced_settings"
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

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        admin = AdminServices(settings = settings),
                    )
                    configureApiRouting(api)
                }

                assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/admin/settings/advanced") { bearerAuth(listenerToken) }.status)
                val read = client.get("/api/v1/admin/settings/advanced") { bearerAuth(adminToken) }
                assertEquals(HttpStatusCode.OK, read.status)
                assertTrue(read.bodyAsText().contains("Kordinator"))
                assertFalse(read.bodyAsText().contains("ldap"))
                assertFalse(read.bodyAsText().contains("smtpPassword"))
                assertFalse(read.bodyAsText().contains("recaptchaSecretKey"))

                val saved = client.put("/api/v1/admin/settings/advanced") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{
                        "downloadLimit":1000,"uploadLimit":2000,
                        "smtpServer":"mail.example","smtpEncryption":"STARTTLS","smtpPort":"587",
                        "smtpUser":"music","smtpFrom":"music@example","recaptchaSiteKey":"site",
                        "captchaEnabled":false,
                        "smtpPassword":"new-secret"
                    }""")
                }
                assertEquals(HttpStatusCode.NoContent, saved.status)
                Mockito.verify(settings).save()
            }
        }
    }
}
