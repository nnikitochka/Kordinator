package su.nnedition.kord.ktor

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.delete
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.dao.bookmark.MediaBookmarkDao
import su.nnedition.kord.service.library.LibraryCatalogService
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.VideoPlaybackSessionService
import su.nnedition.kord.service.VideoBookmarkService
import su.nnedition.kord.service.UserAvatarService
import su.nnedition.kord.service.transcoding.TranscodingService
import org.mockito.Mockito
import java.nio.file.Path
import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.LibraryServices
import su.nnedition.kord.api.services.PlaybackServices

class VideoApiTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun videoJsonBodyErrorsKeepEndpointSpecificInvalidRequests() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:video_body_errors_${home.fileName}"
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
            val adminTokenPlayer = auth.testPlayer(adminToken)
            val mediaFiles = Mockito.mock(MediaFileService::class.java)
            val video = MediaFile().apply {
                id = 7
                folderId = 1
                mediaType = MediaFile.MediaType.VIDEO
                format = "mp4"
                present = true
            }
            Mockito.`when`(mediaFiles.getMediaFile(7)).thenReturn(video)
            val playback = VideoPlaybackSessionService(mediaFiles, Mockito.mock(TranscodingService::class.java), home.resolve("hls"))
            val bookmarks = Mockito.mock(VideoBookmarkService::class.java)
            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        library = LibraryServices(files = mediaFiles),
                        playback = PlaybackServices(videoBookmarks = bookmarks, video = playback),
                    )
                    configureApiRouting(api)
                }
                assertVideoBodyErrors(client, adminToken)
            }
        }
    }

    @Test
    fun listsVideosOnlyFromLibrariesAssignedToTheCurrentUser() {
        val musicRoot = home.resolve("music")
        Files.createDirectories(musicRoot)
        val runtime = ApiRuntimeFixture(home.resolve("runtime"), musicRoot, "kordinator_videos_core_${home.fileName}")
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_videos_api_${home.fileName}"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })
        try {
            dataSource.use {
                KordinatorDatabase.migrate(dataSource)
                val auth = LocalAuthService(LocalAuthDao(dataSource))
                val adminId = auth.createInitialAdmin("admin", "a strong password for tests")
                val listenerId = auth.createUser("listener", "listener password for tests")
                val adminToken = auth.login("admin", "a strong password for tests")!!.token
                val adminTokenPlayer = auth.testPlayer(adminToken)
                val listenerToken = auth.login("listener", "listener password for tests")!!.token
                val listenerTokenPlayer = auth.testPlayer(listenerToken)
                val library = runtime.mediaFolderService.getAllMusicFolders(true, true).single()
                val changed = Instant.now()
                val videos = listOf("Concert A", "Concert B").mapIndexed { index, title ->
                    MediaFile().apply {
                        path = "video-$index.mp4"
                        folderId = library.id
                        mediaType = MediaFile.MediaType.VIDEO
                        format = "mp4"
                        this.title = title
                        artist = "Live Artist"
                        duration = 90.0 + index
                        fileSize = 1_000L + index
                        width = 1920
                        height = 1080
                        parentPath = ""
                        created = changed
                        this.changed = changed
                        lastScanned = changed
                        childrenLastUpdated = changed
                        present = true
                    }.also { video -> runtime.runtime.createPersistenceGraph().daos.mediaFileDao.createOrUpdateMediaFile(video) { } }
                }
                val mediaFileDao = runtime.runtime.createPersistenceGraph().daos.mediaFileDao
                val mediaFileService = Mockito.mock(MediaFileService::class.java)
                videos.forEach { video -> Mockito.`when`(mediaFileService.getMediaFile(video.id!!)).thenReturn(video) }
                val avatarService = UserAvatarService(home.resolve("avatars").resolve("accounts"))
                val playbackService = VideoPlaybackSessionService(
                    mediaFileService, Mockito.mock(TranscodingService::class.java), home.resolve("hls"),
                )
                val videoBookmarkService = VideoBookmarkService(MediaBookmarkDao(dataSource), mediaFileService)
                testApplication {
                    application {
                        val api = ApiContext(
                            accounts = AccountServices(auth = auth, avatars = avatarService),
                            library = LibraryServices(
                                folders = runtime.mediaFolderService,
                                files = mediaFileService,
                                catalog = LibraryCatalogService(mediaFileDao, runtime.mediaFolderService),
                            ),
                            playback = PlaybackServices(
                                videoBookmarks = videoBookmarkService,
                                video = playbackService,
                            ),
                        )
                        configureApiRouting(api)
                    }

                    val hidden = client.get("/api/v1/videos") { bearerAuth(listenerToken) }
                    assertEquals(HttpStatusCode.OK, hidden.status)
                    assertEquals(0, jacksonObjectMapper().readTree(hidden.bodyAsText()).get("items").size())
                    val videoId = requireNotNull(videos.first().id)
                    val hiddenPlayback = client.post("/api/v1/videos/$videoId/playback-sessions") {
                        playerAuth(listenerToken, listenerTokenPlayer)
                        contentType(ContentType.Application.Json)
                        setBody("{}")
                    }
                    assertEquals(HttpStatusCode.NotFound, hiddenPlayback.status)

                    val first = client.get("/api/v1/videos?limit=1") { bearerAuth(adminToken) }
                    assertEquals(HttpStatusCode.OK, first.status)
                    val firstBody = jacksonObjectMapper().readTree(first.bodyAsText())
                    assertEquals(1, firstBody.get("items").size())
                    assertEquals("Concert A", firstBody.get("items")[0].get("title").asText())
                    assertEquals(1920, firstBody.get("items")[0].get("width").asInt())
                    assertTrue(firstBody.get("hasMore").asBoolean())
                    assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/me/avatar") { bearerAuth(adminToken) }.status)

                    assertTrue(auth.setAllowedLibraries(listenerId, setOf(library.id!!.toLong())))
                    val visible = client.get("/api/v1/videos") { bearerAuth(listenerToken) }
                    assertEquals(2, jacksonObjectMapper().readTree(visible.bodyAsText()).get("items").size())
                    val unauthenticatedBookmarks = client.get("/api/v1/me/video-bookmarks")
                    assertEquals(HttpStatusCode.Unauthorized, unauthenticatedBookmarks.status)
                    val hiddenBookmark = client.put("/api/v1/videos/$videoId/bookmark") {
                        bearerAuth(adminToken)
                        contentType(ContentType.Application.Json)
                        setBody("""{"positionMillis":10000}""")
                    }
                    assertEquals(HttpStatusCode.NoContent, hiddenBookmark.status)
                    val privateBookmarks = client.get("/api/v1/me/video-bookmarks") { bearerAuth(listenerToken) }
                    assertEquals(0, jacksonObjectMapper().readTree(privateBookmarks.bodyAsText()).get("count").asInt())
                    val savedBookmark = client.put("/api/v1/videos/$videoId/bookmark") {
                        bearerAuth(listenerToken)
                        contentType(ContentType.Application.Json)
                        setBody("""{"positionMillis":10000,"comment":"resume here"}""")
                    }
                    assertEquals(HttpStatusCode.NoContent, savedBookmark.status)
                    val bookmarkList = jacksonObjectMapper().readTree(
                        client.get("/api/v1/me/video-bookmarks") { bearerAuth(listenerToken) }.bodyAsText(),
                    )
                    assertEquals(1, bookmarkList.get("count").asInt())
                    assertEquals(videoId, bookmarkList.get("items")[0].get("videoId").asInt())
                    assertEquals("resume here", bookmarkList.get("items")[0].get("comment").asText())
                    assertEquals(HttpStatusCode.BadRequest, client.put("/api/v1/videos/$videoId/bookmark") {
                        bearerAuth(listenerToken)
                        contentType(ContentType.Application.Json)
                        setBody("""{"positionMillis":-1}""")
                    }.status)
                    val nearEnd = client.put("/api/v1/videos/$videoId/bookmark") {
                        bearerAuth(listenerToken)
                        contentType(ContentType.Application.Json)
                        setBody("""{"positionMillis":40000}""")
                    }
                    assertEquals(HttpStatusCode.NoContent, nearEnd.status)
                    assertEquals(0, jacksonObjectMapper().readTree(
                        client.get("/api/v1/me/video-bookmarks") { bearerAuth(listenerToken) }.bodyAsText(),
                    ).get("count").asInt())

                    val createdSession = client.post("/api/v1/videos/$videoId/playback-sessions") {
                        playerAuth(listenerToken, listenerTokenPlayer)
                        contentType(ContentType.Application.Json)
                        setBody("{}")
                    }
                    assertEquals(HttpStatusCode.Created, createdSession.status, createdSession.bodyAsText())
                    val sessionJson = jacksonObjectMapper().readTree(createdSession.bodyAsText())
                    val playlistUrl = sessionJson.get("playlistUrl").asText()
                    val otherPlayer = client.registerTestPlayer(listenerToken)
                    assertEquals(HttpStatusCode.NotFound, client.get(playlistUrl) { playerAuth(listenerToken, otherPlayer) }.status)
                    val playlist = client.get(playlistUrl) { playerAuth(listenerToken, listenerTokenPlayer) }
                    assertEquals(HttpStatusCode.OK, playlist.status)
                    assertTrue(playlist.bodyAsText().contains("segments/0.ts"))
                    val outOfRangeSegment = client.get("/api/v1/videos/$videoId/playback-sessions/${sessionJson.get("id").asText()}/segments/99.ts") {
                        playerAuth(listenerToken, listenerTokenPlayer)
                    }
                    assertEquals(HttpStatusCode.BadRequest, outOfRangeSegment.status)
                    assertEquals(HttpStatusCode.NotFound, client.get(playlistUrl) { playerAuth(adminToken, adminTokenPlayer) }.status)
                    assertEquals(HttpStatusCode.NoContent, client.delete("/api/v1/videos/$videoId/playback-sessions/${sessionJson.get("id").asText()}") {
                        playerAuth(listenerToken, listenerTokenPlayer)
                    }.status)

                    val invalidLimit = client.get("/api/v1/videos?limit=bad") { bearerAuth(adminToken) }
                    assertEquals(HttpStatusCode.BadRequest, invalidLimit.status)
                    val invalidOffset = client.get("/api/v1/videos?offset=-1") { bearerAuth(adminToken) }
                    assertEquals(HttpStatusCode.BadRequest, invalidOffset.status)
                    assertFalse(jacksonObjectMapper().readTree(invalidLimit.bodyAsText()).get("message").asText().isBlank())
                }
                assertFalse(Files.exists(home.resolve("hls")))
            }
        } finally {
            runtime.close()
        }
    }

    private suspend fun assertVideoBodyErrors(client: io.ktor.client.HttpClient, token: String) {
        val tokenPlayer = client.registerTestPlayer(token)
        val playback = client.post("/api/v1/videos/7/playback-sessions") {
            playerAuth(token, tokenPlayer)
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(HttpStatusCode.BadRequest, playback.status)
        assertTrue(playback.bodyAsText().contains("\"code\":\"invalid_request\""))
        assertTrue(playback.bodyAsText().contains("Expected video playback settings as JSON"))

        val bookmark = client.put("/api/v1/videos/7/bookmark") {
            bearerAuth(token)
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(HttpStatusCode.BadRequest, bookmark.status)
        assertTrue(bookmark.bodyAsText().contains("\"code\":\"invalid_request\""))
        assertTrue(bookmark.bodyAsText().contains("Expected non-negative positionMillis and optional comment"))

        val unauthorized = client.put("/api/v1/videos/7/bookmark") {
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(HttpStatusCode.Unauthorized, unauthorized.status)
    }
}
