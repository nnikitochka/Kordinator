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
import su.nnedition.kord.service.transcoding.TranscodingService
import org.mockito.Mockito
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import su.nnedition.kord.api.services.PlaybackServices
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KtorTranscodingSettingsTest {
    @Test
    fun transcodingSettingsAreAdministratorOnlyAndValidateProfileSet() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_transcoding_settings"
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
            val transcoding = Mockito.mock(TranscodingService::class.java)
            val settings = Mockito.mock(SettingsService::class.java)
            Mockito.`when`(settings.getBrand()).thenReturn("Kordinator")
            val previousHome = System.getProperty("kordinator.home")
            val temporaryHome = Files.createTempDirectory("kordinator-transcoding-test")
            System.setProperty("kordinator.home", temporaryHome.toString())

            try {
              testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        playback = PlaybackServices(transcoding = transcoding),
                        admin = AdminServices(settings = settings),
                    )
                    configureApiRouting(api)
                }

                assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/admin/settings/transcoding") { bearerAuth(listenerToken) }.status)
                val read = client.get("/api/v1/admin/settings/transcoding") { bearerAuth(adminToken) }
                assertEquals(HttpStatusCode.OK, read.status)
                assertTrue(read.bodyAsText().contains("Kordinator"))

                val save = client.put("/api/v1/admin/settings/transcoding") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{
                        "profiles":[],"deleteIds":[],"downsampleCommand":"ffmpeg",
                        "hlsCommand":"ffmpeg","videoImageCommand":"ffmpeg",
                        "subtitlesExtractionCommand":"ffmpeg","estimateTimePadding":100,"estimateBytePadding":200
                    }""")
                }
                assertEquals(HttpStatusCode.NoContent, save.status)

                val invalid = client.put("/api/v1/admin/settings/transcoding") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{
                        "profiles":[{"id":999,"name":"bad","sourceFormats":"flac","targetFormat":"mp3","step1":"ffmpeg"}],
                        "deleteIds":[],"downsampleCommand":"","hlsCommand":"",
                        "videoImageCommand":"","subtitlesExtractionCommand":""
                    }""")
                }
                assertEquals(HttpStatusCode.BadRequest, invalid.status)
              }
            } finally {
                if (previousHome == null) System.clearProperty("kordinator.home") else System.setProperty("kordinator.home", previousHome)
                Files.walk(temporaryHome).sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists)
            }
        }
    }
}
