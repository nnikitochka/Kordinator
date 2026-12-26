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
import su.nnedition.kord.api.services.PlaybackServices
import su.nnedition.kord.api.services.UserMediaServices
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.KtorCoreMediaCatalogService
import su.nnedition.kord.service.TrackBookmarkService
import su.nnedition.kord.service.SavedPlayQueueService
import su.nnedition.kord.service.UserRatingService
import su.nnedition.kord.service.ScrobbleService
import su.nnedition.kord.service.TrackNoteService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KtorPlaybackBodyTest {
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
                        collection = UserMediaServices(
                            ratings = Mockito.mock(UserRatingService::class.java),
                            notes = Mockito.mock(TrackNoteService::class.java),
                        ),
                        playback = PlaybackServices(
                            queue = Mockito.mock(SavedPlayQueueService::class.java),
                            bookmarks = Mockito.mock(TrackBookmarkService::class.java),
                            scrobbling = Mockito.mock(ScrobbleService::class.java),
                        ),
                    )
                    configureApiRouting(api)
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
