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
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.runtime.StandaloneDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.KtorCoreMediaCatalogService
import su.nnedition.kord.service.StandaloneBookmarkService
import su.nnedition.kord.service.StandalonePlayQueueService
import su.nnedition.kord.service.StandaloneRatingService
import su.nnedition.kord.service.StandaloneScrobbleService
import su.nnedition.kord.service.StandaloneTrackNoteService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KtorStandalonePlaybackBodyTest {
    @Test
    fun playbackBodyContentTypeErrorsReturnEndpointSpecificInvalidRequests() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:playback_body_errors"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })
        dataSource.use {
            StandaloneDatabase.migrate(dataSource)
            val auth = LocalAuthService(dataSource)
            auth.createInitialAdmin("admin", "a strong password for tests")
            val adminToken = auth.login("admin", "a strong password for tests")!!.token

            testApplication {
                application {
                    configureApiRouting(
                        authService = auth,
                        playQueueService = Mockito.mock(StandalonePlayQueueService::class.java),
                        trackNoteService = Mockito.mock(StandaloneTrackNoteService::class.java),
                        bookmarkService = Mockito.mock(StandaloneBookmarkService::class.java),
                        ratingService = Mockito.mock(StandaloneRatingService::class.java),
                        scrobbleService = Mockito.mock(StandaloneScrobbleService::class.java),
                        mediaCatalogService = Mockito.mock(KtorCoreMediaCatalogService::class.java),
                    )
                }
                assertPlaybackBodyErrors(client, adminToken)
            }
        }
    }

    private suspend fun assertPlaybackBodyErrors(client: HttpClient, token: String) {
        val endpoints = listOf(
            Triple("PUT", "/api/v1/me/play-queue", "Expected trackIds and optional currentTrackId and positionMillis"),
            Triple("PUT", "/api/v1/tracks/1/note", "Expected a non-empty note"),
            Triple("PUT", "/api/v1/tracks/1/bookmark", "Expected non-negative positionMillis and optional comment"),
            Triple("PUT", "/api/v1/tracks/1/rating", "Expected rating from 0 to 5"),
            Triple("PUT", "/api/v1/albums/0.QWxidW0/rating", "Expected rating from 0 to 5"),
            Triple("POST", "/api/v1/tracks/1/scrobble", "Expected optional ISO-8601 time and submission flag"),
        )
        for ((method, path, expectedMessage) in endpoints) {
            val response = if (method == "POST") {
                client.post(path) {
                    bearerAuth(token)
                    contentType(ContentType.Text.Plain)
                    setBody("not json")
                }
            } else {
                client.put(path) {
                    bearerAuth(token)
                    contentType(ContentType.Text.Plain)
                    setBody("not json")
                }
            }
            assertEquals(HttpStatusCode.BadRequest, response.status, path)
            val body = response.bodyAsText()
            assertTrue(body.contains("\"code\":\"invalid_request\""), "$path: $body")
            assertTrue(body.contains(expectedMessage), "$path: $body")
        }
        val unauthorized = client.put("/api/v1/me/play-queue") {
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(HttpStatusCode.Unauthorized, unauthorized.status)
    }
}
