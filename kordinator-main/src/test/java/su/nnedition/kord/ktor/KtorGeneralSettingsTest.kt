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
import su.nnedition.kord.command.GeneralSettingsCommand
import su.nnedition.kord.domain.Theme
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.GeneralSettingsAdministrationService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.transcoding.TranscodingService
import su.nnedition.kord.service.MusicFolderAdministrationService
import org.mockito.Mockito
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import su.nnedition.kord.api.services.PlaybackServices
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KtorGeneralSettingsTest {
    @Test
    fun adminSettingsJsonBodyErrorsKeepEndpointSpecificInvalidRequests() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:admin_settings_body_errors"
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
                        playback = PlaybackServices(
                            transcoding = Mockito.mock(TranscodingService::class.java),
                        ),
                        admin = AdminServices(
                            settings = Mockito.mock(SettingsService::class.java),
                            generalSettings = Mockito.mock(GeneralSettingsAdministrationService::class.java),
                            musicFolders = Mockito.mock(MusicFolderAdministrationService::class.java),
                        ),
                    )
                    configureApiRouting(api)
                }
                assertAdminSettingsBodyErrors(client, adminToken)
            }
        }
    }

    @Test
    fun generalSettingsAreAdministratorOnlyAndValidateBeforeSaving() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_general_settings"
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
            val service = Mockito.mock(GeneralSettingsAdministrationService::class.java)
            val current = GeneralSettingsCommand().apply {
                themes = arrayOf(Theme("dark", "Dark"))
                themeIndex = "0"
            }
            Mockito.`when`(service.settings).thenReturn(current)
            Mockito.`when`(service.availableLocales).thenReturn(arrayOf(Locale.US))

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        admin = AdminServices(generalSettings = service),
                    )
                    configureApiRouting(api)
                }

                assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/admin/settings/general") { bearerAuth(listenerToken) }.status)
                val read = client.get("/api/v1/admin/settings/general") { bearerAuth(adminToken) }
                assertEquals(HttpStatusCode.OK, read.status)
                assertTrue(read.bodyAsText().contains("dark"))
                val save = client.put("/api/v1/admin/settings/general") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{
                        "musicFileTypes":"mp3,flac",
                        "videoFileTypes":"mp4",
                        "coverArtFileTypes":"jpg,png",
                        "coverArtSource":"FILE",
                        "coverArtQuality":80,
                        "coverArtConcurrency":2,
                        "index":"A,B,C",
                        "ignoredArticles":"the,a",
                        "genreSeparators":";",
                        "shortcuts":"",
                        "sortAlbumsByYear":true,
                        "gettingStartedEnabled":false,
                        "welcomeTitle":"Welcome",
                        "welcomeSubtitle":"Music",
                        "welcomeMessage":"Hello",
                        "loginMessage":"",
                        "sessionDuration":"30d",
                        "localeIndex":"0",
                        "themeIndex":"0"
                    }""")
                }
                assertEquals(HttpStatusCode.NoContent, save.status)
                val invalid = client.put("/api/v1/admin/settings/general") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("{}")
                }
                assertEquals(HttpStatusCode.BadRequest, invalid.status)
            }
        }
    }

    private suspend fun assertAdminSettingsBodyErrors(client: io.ktor.client.HttpClient, adminToken: String) {
        val endpoints = listOf(
            "/api/v1/admin/settings/general" to "Expected a JSON general settings object",
            "/api/v1/admin/settings/transcoding" to "Expected a JSON transcoding settings object",
            "/api/v1/admin/settings/advanced" to "Expected a JSON advanced settings object",
            "/api/v1/admin/settings/music-folders" to "Expected a JSON music folder settings object",
        )
        for ((path, expectedMessage) in endpoints) {
            val response = client.put(path) {
                bearerAuth(adminToken)
                contentType(ContentType.Text.Plain)
                setBody("not json")
            }
            assertEquals(HttpStatusCode.BadRequest, response.status, path)
            val body = response.bodyAsText()
            assertTrue(body.contains("\"code\":\"invalid_request\""), "$path: $body")
            assertTrue(body.contains(expectedMessage), "$path: $body")
        }
        val unauthorized = client.put("/api/v1/admin/settings/general") {
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(HttpStatusCode.Unauthorized, unauthorized.status)
    }
}
