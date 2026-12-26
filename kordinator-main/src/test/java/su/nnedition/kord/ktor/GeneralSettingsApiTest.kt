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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import su.nnedition.kord.dao.auth.LocalAuthDao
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeneralSettingsApiTest {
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
            val settings = Mockito.mock(SettingsService::class.java)
            Mockito.`when`(settings.getMusicFileTypes()).thenReturn("mp3,flac")
            val service = GeneralSettingsAdministrationService(settings)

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
                val current = Json.parseToJsonElement(read.bodyAsText()).jsonObject
                assertEquals(JsonPrimitive("mp3,flac"), current["musicFileTypes"])
                val retired = setOf("themeIndex", "themes", "localeIndex", "locales")
                assertTrue(current.keys.none { it in retired })
                val valid = Json.parseToJsonElement("""{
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
                    "sessionDuration":"30d"
                }""").jsonObject
                val save = client.put("/api/v1/admin/settings/general") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody(valid.toString())
                }
                assertEquals(HttpStatusCode.NoContent, save.status)
                Mockito.verify(settings).setCoverArtQuality(80)

                val legacy = JsonObject(valid + mapOf(
                    "coverArtQuality" to JsonPrimitive(81),
                    "themeIndex" to JsonPrimitive("999"),
                    "localeIndex" to JsonPrimitive("999"),
                    "themes" to JsonArray(emptyList()),
                    "locales" to JsonArray(emptyList()),
                ))
                val oldClientSave = client.put("/api/v1/admin/settings/general") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody(legacy.toString())
                }
                assertEquals(HttpStatusCode.NoContent, oldClientSave.status)
                Mockito.verify(settings).setCoverArtQuality(81)

                val unknown = client.put("/api/v1/admin/settings/general") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody(JsonObject(valid + ("unrelatedUnknownKey" to JsonPrimitive(true))).toString())
                }
                assertEquals(HttpStatusCode.BadRequest, unknown.status)
                assertTrue(unknown.bodyAsText().contains("invalid_request"))
                Mockito.verify(settings, Mockito.times(2)).save()

                val invalid = client.put("/api/v1/admin/settings/general") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("{}")
                }
                assertEquals(HttpStatusCode.BadRequest, invalid.status)
                Mockito.verify(settings, Mockito.times(2)).save()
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
