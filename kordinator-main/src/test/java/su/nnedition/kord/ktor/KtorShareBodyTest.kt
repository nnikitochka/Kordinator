package su.nnedition.kord.ktor

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import org.mockito.Mockito
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.CatalogServices
import su.nnedition.kord.api.services.UserMediaServices
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.KtorCoreMediaCatalogService
import su.nnedition.kord.service.CatalogShareService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KtorShareBodyTest {
    @Test
    fun shareBodyContentTypeErrorsReturnEndpointSpecificInvalidRequests() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:share_body_errors"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })
        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            val adminToken = auth.login("admin", "a strong password for tests")!!.token
            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        catalog = CatalogServices(
                            media = Mockito.mock(KtorCoreMediaCatalogService::class.java),
                        ),
                        collection = UserMediaServices(shares = Mockito.mock(CatalogShareService::class.java)),
                    )
                    configureApiRouting(api)
                }
                assertShareBodyErrors(client, adminToken)
            }
        }
    }

    private suspend fun assertShareBodyErrors(client: HttpClient, token: String) {
        val create = client.post("/api/v1/shares") {
            bearerAuth(token)
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(HttpStatusCode.BadRequest, create.status)
        assertTrue(create.bodyAsText().contains("\"code\":\"invalid_request\""))
        assertTrue(create.bodyAsText().contains("Expected trackIds, optional description and expiresAt"))

        val update = client.put("/api/v1/shares/0") {
            bearerAuth(token)
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(HttpStatusCode.BadRequest, update.status)
        assertTrue(update.bodyAsText().contains("\"code\":\"invalid_request\""))
        assertTrue(update.bodyAsText().contains("Expected description and expiresAt"))

        val unauthorized = client.post("/api/v1/shares") {
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(HttpStatusCode.Unauthorized, unauthorized.status)
    }
}
