package su.nnedition.kord.ktor

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.mockito.Mockito
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import su.nnedition.kord.domain.user.UserSettings
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.api.services.CatalogServices
import su.nnedition.kord.api.services.PlaybackServices
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.dao.listening.ListeningDao
import su.nnedition.kord.domain.catalog.CatalogTrack
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.MediaCatalogService
import su.nnedition.kord.service.listening.ListeningService

class PlayerRegistrationTest {
    @Test
    fun registrationBindsRequestsAndLiveStateToOneSession() {
        HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:players_${UUID.randomUUID()}"
            username = "sa"
        }).use { db ->
            KordinatorDatabase.migrate(db)
            var now = Instant.now()
            val clock = object : Clock() {
                override fun instant() = now
                override fun getZone() = ZoneOffset.UTC
                override fun withZone(zone: java.time.ZoneId) = this
            }
            val auth = LocalAuthService(LocalAuthDao(db), clock)
            val password = "long enough password"
            val ownerId = auth.createInitialAdmin("owner", password)
            val preferences = UserSettings("owner").apply { nowPlayingAllowed = false }
            val settings = Mockito.mock(SettingsService::class.java)
            Mockito.`when`(settings.getUserSettings(ownerId, "owner")).thenReturn(preferences)
            auth.createUser("listener", password)
            val owner = auth.login("owner", password)!!.token
            val second = auth.login("owner", password)!!.token
            val listener = auth.login("listener", password)!!.token
            val catalog = Mockito.mock(MediaCatalogService::class.java)
            val track = CatalogTrack(7, 1, "song.flac", "Song", "Artist", null, null, null, null, null, null, 60, 0, Instant.EPOCH)
            Mockito.`when`(catalog.track(7, null)).thenReturn(track)
            Mockito.`when`(catalog.tracksByCoreIds(listOf(7L), null)).thenReturn(listOf(track))
            testApplication {
                application {
                    configureApiRouting(ApiContext(
                        accounts = AccountServices(auth = auth),
                        admin = AdminServices(settings = settings),
                        catalog = CatalogServices(media = catalog),
                        playback = PlaybackServices(listening = ListeningService(ListeningDao(db), catalog)),
                    ))
                }
                val id = client.registerTestPlayer(owner)
                val session = UUID.randomUUID()
                val resource = "/api/v1/tracks/7/stream"
                assertEquals(400, client.get(resource) { bearerAuth(owner) }.status.value)
                assertEquals(400, client.head("/api/v1/tracks/7/download") { bearerAuth(owner) }.status.value)
                assertEquals(400, client.get("/api/v1/albums/7/download") { bearerAuth(owner) }.status.value)
                assertEquals(403, client.get(resource) { playerAuth(second, id) }.status.value)
                assertEquals(403, client.get(resource) { playerAuth(listener, id) }.status.value)
                assertEquals(403, client.get("/api/v1/admin/players") { bearerAuth(listener) }.status.value)
                assertEquals("[]", client.get("/api/v1/me/players") { bearerAuth(listener) }.bodyAsText())
                suspend fun feed(token: String) = client.get("/api/v1/now-playing") { bearerAuth(token) }.bodyAsText()
                suspend fun playing() = client.get("/api/v1/admin/now-playing") { bearerAuth(owner) }.bodyAsText()
                suspend fun report(state: String) = client.put("/api/v1/me/player/playback") {
                    playerAuth(owner, id)
                    contentType(ContentType.Application.Json)
                    setBody("""{"state":"$state","trackId":7,"sessionId":"$session","positionMs":100}""")
                }.status
                suspend fun interval(sid: UUID) = client.post("/api/v1/listening/segments") {
                    playerAuth(owner, id)
                    contentType(ContentType.Application.Json)
                    setBody("""{"events":[{"eventId":"${UUID.randomUUID()}","sessionId":"$sid","trackId":7,"startMs":0,"endMs":4000}]}""")
                }.status
                assertEquals(HttpStatusCode.NoContent, report("PLAYING"))
                assertEquals("[]", feed(owner))
                assertTrue(playing().contains(id))
                preferences.nowPlayingAllowed = true
                assertTrue(feed(owner).contains(id))
                assertEquals("[]", feed(listener))
                assertEquals(HttpStatusCode.OK, interval(UUID.randomUUID()))
                assertTrue(playing().contains(""""positionMs":100"""))
                assertEquals(HttpStatusCode.OK, interval(session))
                assertTrue(playing().contains(""""positionMs":4000"""))
                val history = client.get("/api/v1/listening/history") { bearerAuth(owner) }
                assertTrue(history.bodyAsText().contains(""""playerId":"$id""""))
                assertEquals(HttpStatusCode.NoContent, report("PAUSED"))
                assertEquals(HttpStatusCode.OK, interval(session))
                assertEquals("[]", playing())
                assertEquals("[]", feed(owner))
                val principal = requireNotNull(auth.authenticate(owner))
                auth.players.scrobbled(principal, id, 7, now.minusSeconds(120))
                auth.players.scrobbled(principal, id, 7, now.minusSeconds(300))
                assertTrue(feed(owner).contains(""""minutesAgo":2"""))
                assertEquals("[]", playing())
                assertEquals(HttpStatusCode.NoContent, report("PLAYING"))
                assertTrue(feed(owner).contains(""""minutesAgo":0"""))
                now = now.plusSeconds(46)
                assertEquals("[]", playing())
                assertTrue(client.get("/api/v1/me/players") { bearerAuth(owner) }.bodyAsText().contains("OFFLINE"))
                now = now.plusSeconds(3600)
                assertEquals("[]", feed(owner))
                suspend fun bind() = client.post("/api/v1/players") {
                    bearerAuth(second)
                    contentType(ContentType.Application.Json)
                    setBody("""{"client":"Kord","version":"1","platform":"Linux","id":"$id"}""")
                }
                assertTrue(bind().bodyAsText().contains(id))
                assertEquals(HttpStatusCode.Forbidden, report("PLAYING"))
                assertEquals(HttpStatusCode.NoContent, client.put("/api/v1/admin/players/$id") {
                    bearerAuth(owner)
                    contentType(ContentType.Application.Json)
                    setBody("""{"enabled":false}""")
                }.status)
                assertEquals(HttpStatusCode.Forbidden, report("PLAYING"))
                assertEquals(HttpStatusCode.Forbidden, bind().status)
                val other = client.registerTestPlayer(listener)
                assertEquals(404, client.delete("/api/v1/me/players/$other") { bearerAuth(owner) }.status.value)
                assertEquals(204, client.delete("/api/v1/me/players/$other") { bearerAuth(listener) }.status.value)
                assertEquals(403, client.get(resource) { playerAuth(listener, other) }.status.value)
            }
        }
    }
}
