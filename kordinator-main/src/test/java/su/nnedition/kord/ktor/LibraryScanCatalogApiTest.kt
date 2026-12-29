package su.nnedition.kord.ktor

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.head
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.delete
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.delay
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.dao.user.FavoriteDao
import su.nnedition.kord.dao.library.LibraryScanDao
import su.nnedition.kord.dao.catalog.CatalogQueries
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.library.scan.LibraryScanService
import su.nnedition.kord.service.FavoriteService
import su.nnedition.kord.service.media.MediaFileService
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.CatalogServices
import su.nnedition.kord.api.services.LibraryServices
import su.nnedition.kord.api.services.PlaybackServices
import su.nnedition.kord.api.services.UserMediaServices
import su.nnedition.kord.service.transcoding.TranscodingService
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LibraryScanCatalogApiTest {
    @TempDir
    lateinit var musicRoot: Path

    @Test
    fun scanIndexesCoreMediaMetadataAndExposesPaginatedCatalog() {
        Files.writeString(musicRoot.resolve("01 - First Track.mp3"), "not a decodable audio file")
        val coverBytes = ByteArrayOutputStream().use { output ->
            ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", output)
            output.toByteArray()
        }
        Files.write(musicRoot.resolve("cover.png"), coverBytes)
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_scan_api_${musicRoot.fileName}"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 4
        })

        val runtime = ApiRuntimeFixture(musicRoot.resolveSibling("runtime"), musicRoot, "kordinator_scan_core_${musicRoot.fileName}")
        try {
            dataSource.use {
                KordinatorDatabase.migrate(dataSource)
                val auth = LocalAuthService(LocalAuthDao(dataSource))
                auth.createInitialAdmin("admin", "a strong password for tests")
                val token = auth.login("admin", "a strong password for tests")!!.token
                val tokenPlayer = auth.testPlayer(token)
                val listenerId = auth.createUser("listener", "listener password for tests")
                val listenerToken = auth.login("listener", "listener password for tests")!!.token
                val listenerTokenPlayer = auth.testPlayer(listenerToken)
                val library = runtime.mediaFolderService.getAllMusicFolders(true, true).single()
                val libraryId = requireNotNull(library.id)
                val coreCatalog = mockCoreCatalog(
                    runtime,
                    library,
                    "01 - First Track.mp3",
                    "01 - First Track",
                    Files.size(musicRoot.resolve("01 - First Track.mp3")),
                )
                val coreTrackId = runtime.coreDataSource.connection.use { connection ->
                    connection.prepareStatement("SELECT id FROM media_file WHERE path = ? AND folder_id = ?").use { statement ->
                        statement.setString(1, "01 - First Track.mp3")
                        statement.setInt(2, libraryId)
                        statement.executeQuery().use { rows -> rows.next(); rows.getLong(1) }
                    }
                }
                val scanService = LibraryScanService(
                    LibraryScanDao(dataSource),
                    runtime.mediaFolderService,
                    coreCatalog.mediaFileService,
                    coreCatalog.mediaScannerService,
                )
                val mediaCatalogService = su.nnedition.kord.service.MediaCatalogService(CatalogQueries(runtime.coreDataSource, dataSource))
                org.mockito.Mockito.`when`(coreCatalog.mediaFileService.getMediaFile(coreTrackId.toInt())).thenAnswer {
                    (runtime.runtime.createPersistenceGraph().daos.mediaFileDao.getMediaFile(coreTrackId.toInt())
                        ?: error("Expected seeded track to be available in the media-file DAO")).apply { duration = 30.0 }
                }
                val favoriteService = FavoriteService(FavoriteDao(dataSource), mediaCatalogService)
                val mapper = jacksonObjectMapper()
                val transcoding = org.mockito.Mockito.mock(TranscodingService::class.java)
                val profile = su.nnedition.kord.domain.Transcoding(1, "test audio", "mp3", "opus", "ffmpeg -i %s -f opus -", null, null, true)
                org.mockito.Mockito.`when`(transcoding.allTranscodings).thenReturn(listOf(profile))
                val starts = mutableListOf<Double>()
                val closedTranscodes = java.util.concurrent.atomic.AtomicInteger()
                org.mockito.Mockito.`when`(transcoding.openTranscodedInputStream(anyTranscodingParameters())).thenAnswer { invocation ->
                    val parameters = invocation.getArgument<TranscodingService.Parameters>(0)
                    assertEquals(128, parameters.maxBitRate)
                    assertEquals(profile, parameters.transcoding)
                    starts.add(parameters.audioStartSeconds!!)
                    object : java.io.ByteArrayInputStream("encoded audio".toByteArray()) {
                        override fun close() { closedTranscodes.incrementAndGet(); super.close() }
                    }
                }


                testApplication {
                    application {
                        val api = ApiContext(
                            accounts = AccountServices(auth = auth),
                            library = LibraryServices(
                                folders = runtime.mediaFolderService,
                                files = coreCatalog.mediaFileService,
                                scans = scanService,
                            ),
                            catalog = CatalogServices(media = mediaCatalogService),
                            collection = UserMediaServices(favorites = favoriteService),
                            playback = PlaybackServices(transcoding = transcoding),
                        )
                        configureApiRouting(api)
                    }

                val started = client.post("/api/v1/admin/libraries/$libraryId/scan") { bearerAuth(token) }
                assertEquals(202, started.status.value)
                val scanId = mapper.readTree(started.bodyAsText()).get("id").asText()

                var state = "QUEUED"
                for (attempt in 0 until 100) {
                    val status = client.get("/api/v1/admin/libraries/$libraryId/scan") { bearerAuth(token) }
                    state = mapper.readTree(status.bodyAsText()).get("state").asText()
                    if (state == "COMPLETED" || state == "FAILED") break
                    delay(25)
                }
                assertEquals("COMPLETED", state, "scan $scanId should complete")
                org.mockito.Mockito.verify(coreCatalog.mediaScannerService).startOrJoinScan(automatic = false)

                assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/tracks/$coreTrackId") {
                    bearerAuth(listenerToken)
                }.status)
                val grantLibrary = client.put("/api/v1/admin/users/$listenerId/libraries") {
                    bearerAuth(token)
                    contentType(ContentType.Application.Json)
                    setBody("""{"libraryIds":[$libraryId]}""")
                }
                assertEquals(HttpStatusCode.NoContent, grantLibrary.status)
                val userLibraries = client.get("/api/v1/admin/users/$listenerId/libraries") { bearerAuth(token) }
                assertEquals(HttpStatusCode.OK, userLibraries.status)
                assertEquals(listOf(libraryId.toLong()), mapper.readTree(userLibraries.bodyAsText()).map { it.asLong() })
                val listenerCatalog = client.get("/api/v1/tracks?libraryId=$libraryId") {
                    bearerAuth(listenerToken)
                }
                assertEquals(HttpStatusCode.OK, listenerCatalog.status)
                assertEquals(1, mapper.readTree(listenerCatalog.bodyAsText()).get("total").asInt())
                val deniedLibrary = client.get("/api/v1/tracks?libraryId=${libraryId + 1}") {
                    bearerAuth(listenerToken)
                }
                assertEquals(HttpStatusCode.NotFound, deniedLibrary.status)
                val revokeLibrary = client.put("/api/v1/admin/users/$listenerId/libraries") {
                    bearerAuth(token)
                    contentType(ContentType.Application.Json)
                    setBody("""{"libraryIds":[]}""")
                }
                assertEquals(HttpStatusCode.NoContent, revokeLibrary.status)
                assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/tracks/$coreTrackId") {
                    bearerAuth(listenerToken)
                }.status)
                assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/tracks/$coreTrackId/stream") {
                    playerAuth(listenerToken, listenerTokenPlayer)
                }.status)

                val catalog = client.get("/api/v1/tracks?libraryId=$libraryId&q=first&limit=10&offset=0") {
                    bearerAuth(token)
                }
                assertEquals(200, catalog.status.value)
                assertEquals(401, client.get("/api/v1/tracks").status.value)
                val catalogBody = mapper.readTree(catalog.bodyAsText())
                val items = catalogBody.get("items")
                assertEquals(1, items.size())
                assertEquals(1, catalogBody.get("total").asInt())
                assertEquals(coreTrackId, items[0].get("id").asLong())
                assertEquals("01 - First Track", items[0].get("title").asText())
                assertTrue(items[0].get("relativePath").asText().endsWith("01 - First Track.mp3"))

                val mediaDao = runtime.runtime.createPersistenceGraph().daos.mediaFileDao
                val indexedTrack = requireNotNull(mediaDao.getMediaFile(coreTrackId.toInt())).apply {
                    artist = "Test Artist"
                    artists = listOf("Test Artist")
                    albumArtist = "Test Artist"
                    albumName = "Test Album"
                    duration = 213.0
                    discNumber = 2
                    trackNumber = 7
                    year = 1997
                    genre = "Test Genre"
                }
                mediaDao.createOrUpdateMediaFile(indexedTrack) {}

                val albums = client.get("/api/v1/albums?libraryId=$libraryId") { bearerAuth(token) }
                assertEquals(200, albums.status.value)
                val albumItems = mapper.readTree(albums.bodyAsText()).get("items")
                assertEquals(1, albumItems.size())
                assertEquals("Test Album", albumItems[0].get("name").asText())
                assertEquals("Test Artist", albumItems[0].get("artist").asText())
                assertEquals(213, albumItems[0].get("durationSeconds").asInt())
                assertEquals(1997, albumItems[0].get("year").asInt())
                assertEquals("Test Genre", albumItems[0].get("genre").asText())
                val albumDetails = client.get("/api/v1/albums/${albumItems[0].get("id").asText()}") { bearerAuth(token) }
                assertEquals(200, albumDetails.status.value)
                assertEquals(1, mapper.readTree(albumDetails.bodyAsText()).get("tracks").size())
                val albumTrack = mapper.readTree(albumDetails.bodyAsText()).get("tracks")[0]
                assertEquals(2, albumTrack.get("discNumber").asInt())
                assertEquals(7, albumTrack.get("trackNumber").asInt())
                assertEquals(1997, albumTrack.get("year").asInt())
                assertEquals("Test Genre", albumTrack.get("genre").asText())
                assertEquals(401, client.get("/api/v1/albums").status.value)
                assertEquals(400, client.get("/api/v1/albums?limit=0") { bearerAuth(token) }.status.value)
                assertEquals(400, client.get("/api/v1/albums/invalid") { bearerAuth(token) }.status.value)

                val artists = client.get("/api/v1/artists?libraryId=$libraryId") { bearerAuth(token) }
                assertEquals(200, artists.status.value)
                val artistItems = mapper.readTree(artists.bodyAsText()).get("items")
                assertEquals(1, artistItems.size())
                assertEquals("Test Artist", artistItems[0].get("name").asText())
                assertEquals(1, artistItems[0].get("albumCount").asInt())
                assertEquals(1, artistItems[0].get("trackCount").asInt())
                val artistDetails = client.get("/api/v1/artists/${artistItems[0].get("id").asText()}") { bearerAuth(token) }
                assertEquals(200, artistDetails.status.value)
                assertEquals(1, mapper.readTree(artistDetails.bodyAsText()).get("tracks").size())
                assertEquals(401, client.get("/api/v1/artists").status.value)
                assertEquals(400, client.get("/api/v1/artists?offset=-1") { bearerAuth(token) }.status.value)

                val search = client.get("/api/v1/search?query=first&limit=1") { bearerAuth(token) }
                assertEquals(200, search.status.value)
                val searchBody = mapper.readTree(search.bodyAsText())
                assertEquals(1, searchBody.get("totalHits").asInt())
                assertEquals(items[0].get("id").asLong(), searchBody.get("tracks")[0].get("id").asLong())
                assertEquals(401, client.get("/api/v1/search?query=first").status.value)
                assertEquals(400, client.get("/api/v1/search?query=first&limit=0") { bearerAuth(token) }.status.value)

                val trackId = items[0].get("id").asLong()
                val trackDetails = client.get("/api/v1/tracks/$trackId") { bearerAuth(token) }
                assertEquals(200, trackDetails.status.value)
                assertEquals(trackId, mapper.readTree(trackDetails.bodyAsText()).get("id").asLong())
                assertEquals(204, client.put("/api/v1/tracks/$trackId/favorite") { bearerAuth(token) }.status.value)
                assertEquals(204, client.put("/api/v1/tracks/$trackId/favorite") { bearerAuth(token) }.status.value)
                val favorites = client.get("/api/v1/favorites/tracks?limit=10") { bearerAuth(token) }
                assertEquals(200, favorites.status.value)
                assertEquals(1, mapper.readTree(favorites.bodyAsText()).get("total").asInt())
                assertEquals(trackId, mapper.readTree(favorites.bodyAsText()).get("items")[0].get("id").asLong())
                dataSource.connection.use { connection ->
                    connection.prepareStatement("SELECT track_id FROM favorite_track WHERE user_id = ?").use { statement ->
                        statement.setLong(1, auth.authenticate(token)!!.id)
                        statement.executeQuery().use { rows -> rows.next(); assertEquals(coreTrackId, rows.getLong(1)) }
                    }
                }
                assertEquals(401, client.get("/api/v1/favorites/tracks").status.value)
                assertEquals(400, client.get("/api/v1/favorites/tracks?limit=0") { bearerAuth(token) }.status.value)
                assertEquals(204, client.delete("/api/v1/tracks/$trackId/favorite") { bearerAuth(token) }.status.value)
                assertEquals(0, mapper.readTree(client.get("/api/v1/favorites/tracks") { bearerAuth(token) }.bodyAsText()).get("total").asInt())
                assertEquals(401, client.get("/api/v1/tracks/$trackId").status.value)
                assertEquals(404, client.get("/api/v1/tracks/999999") { bearerAuth(token) }.status.value)
                assertEquals(400, client.get("/api/v1/tracks/-1") { bearerAuth(token) }.status.value)
                val fullStream = client.get("/api/v1/tracks/$trackId/stream") { playerAuth(token, tokenPlayer) }
                assertEquals(200, fullStream.status.value, fullStream.bodyAsText())
                assertEquals(401, client.get("/api/v1/tracks/$trackId/stream").status.value)
                assertEquals("bytes", fullStream.headers["Accept-Ranges"])
                assertTrue("not a decodable audio file".toByteArray().contentEquals(fullStream.bodyAsBytes()))
                val encodedUrl = "/api/v1/tracks/$trackId/stream?format=opus&bitrateKbps=128"
                assertEquals(HttpStatusCode.Unauthorized, client.get(encodedUrl).status)
                assertEquals(HttpStatusCode.NotFound, client.get(encodedUrl) { playerAuth(listenerToken, listenerTokenPlayer) }.status)
                assertEquals(HttpStatusCode.OK, client.head(encodedUrl) { playerAuth(token, tokenPlayer) }.status)
                org.mockito.Mockito.verify(transcoding, org.mockito.Mockito.never()).openTranscodedInputStream(anyTranscodingParameters())
                val encoded = client.get(encodedUrl) { playerAuth(token, tokenPlayer); header("If-None-Match", fullStream.headers["ETag"]!!) }
                assertEquals(HttpStatusCode.OK, encoded.status)
                assertEquals("audio/ogg", encoded.headers["Content-Type"]?.substringBefore(';'))
                assertEquals("private, no-store", encoded.headers["Cache-Control"])
                assertEquals("none", encoded.headers["Accept-Ranges"])
                assertEquals(null, encoded.headers["ETag"])
                assertEquals("encoded audio", encoded.bodyAsText())
                assertTrue(closedTranscodes.get() > 0)
                assertEquals(HttpStatusCode.OK, client.get("$encodedUrl&startSeconds=12.5") { playerAuth(token, tokenPlayer) }.status)
                assertEquals(listOf(0.0, 12.5), starts)
                for (start in listOf("bad", "NaN", "Infinity", "-1", "30", "100")) {
                    assertEquals(HttpStatusCode.BadRequest, client.get("$encodedUrl&startSeconds=$start") { playerAuth(token, tokenPlayer) }.status)
                }
                profile.step1 = "custom-encoder %s"
                assertEquals(HttpStatusCode.NotAcceptable, client.get("$encodedUrl&startSeconds=1") { playerAuth(token, tokenPlayer) }.status)
                profile.step1 = "ffmpeg -i %s -f opus -"

                for (suffix in listOf("format=opus&bitrateKbps=bad", "format=opus&bitrateKbps=0", "format=opus&bitrateKbps=321", "format=")) {
                    assertEquals(HttpStatusCode.BadRequest, client.get("/api/v1/tracks/$trackId/stream?$suffix") { playerAuth(token, tokenPlayer) }.status)
                }
                assertEquals(HttpStatusCode.NotAcceptable, client.get("/api/v1/tracks/$trackId/stream?format=flac") { playerAuth(token, tokenPlayer) }.status)
                assertEquals(HttpStatusCode.BadRequest, client.get(encodedUrl) { playerAuth(token, tokenPlayer); header("Range", "bytes=0-9") }.status)
                assertDisconnectStopsTranscoder(encodedUrl, token, auth, scanService, mediaCatalogService,
                    coreCatalog.mediaFileService, transcoding)
                org.mockito.Mockito.doReturn(java.io.ByteArrayInputStream(byteArrayOf())).`when`(transcoding)
                    .openTranscodedInputStream(anyTranscodingParameters())
                assertEquals(HttpStatusCode.ServiceUnavailable, client.get(encodedUrl) { playerAuth(token, tokenPlayer) }.status)
                org.mockito.Mockito.doThrow(java.io.IOException("missing executable")).`when`(transcoding)
                    .openTranscodedInputStream(anyTranscodingParameters())
                assertEquals(HttpStatusCode.ServiceUnavailable, client.get(encodedUrl) { playerAuth(token, tokenPlayer) }.status)
                val streamEtag = requireNotNull(fullStream.headers["ETag"])
                val streamModified = requireNotNull(fullStream.headers["Last-Modified"])
                assertEquals(304, client.get("/api/v1/tracks/$trackId/stream") {
                    playerAuth(token, tokenPlayer)
                    header("If-None-Match", streamEtag)
                }.status.value)
                assertEquals(304, client.get("/api/v1/tracks/$trackId/stream") {
                    playerAuth(token, tokenPlayer)
                    header("If-Modified-Since", streamModified)
                }.status.value)

                for (ifRange in listOf("Thu, 01 Jan 1970 00:00:00 GMT", "invalid", streamEtag)) {
                    val changed = client.get("/api/v1/tracks/$trackId/stream") {
                        playerAuth(token, tokenPlayer); header("Range", "bytes=0-3"); header("If-Range", ifRange)
                    }
                    assertEquals(HttpStatusCode.OK, changed.status)
                    assertTrue(fullStream.bodyAsBytes().contentEquals(changed.bodyAsBytes()))
                }
                val unchangedRange = client.get("/api/v1/tracks/$trackId/stream") {
                    playerAuth(token, tokenPlayer); header("Range", "bytes=0-3"); header("If-Range", streamModified)
                }
                assertEquals(HttpStatusCode.PartialContent, unchangedRange.status)
                assertEquals("not ", unchangedRange.bodyAsText())

                val artwork = client.get("/api/v1/tracks/$trackId/artwork") { bearerAuth(token) }
                assertEquals(200, artwork.status.value)
                assertEquals("image/png", artwork.headers["Content-Type"]?.substringBefore(';'))
                assertTrue(coverBytes.contentEquals(artwork.bodyAsBytes()))
                assertEquals(null, artwork.headers["Last-Modified"])
                val artworkEtag = requireNotNull(artwork.headers["ETag"])
                assertTrue(artwork.headers["Cache-Control"]!!.contains("max-age=300"))
                assertEquals(304, client.get("/api/v1/tracks/$trackId/artwork") {
                    bearerAuth(token)
                    header("If-None-Match", artworkEtag)
                }.status.value)
                Files.delete(musicRoot.resolve("cover.png"))
                assertAlbumartJpegServed(client, token, trackId, musicRoot)
                val fallbackArtwork = client.get("/api/v1/tracks/$trackId/artwork") { bearerAuth(token) }
                val defaultCover = requireNotNull(javaClass.getResourceAsStream(
                    "/su/nnedition/kord/controller/default_cover.jpg",
                )).use { it.readBytes() }
                assertEquals(200, fallbackArtwork.status.value)
                assertEquals("image/jpeg", fallbackArtwork.headers["Content-Type"]?.substringBefore(';'))
                assertTrue(defaultCover.contentEquals(fallbackArtwork.bodyAsBytes()))
                assertEquals(401, client.get("/api/v1/tracks/$trackId/artwork").status.value)
                assertEquals(404, client.get("/api/v1/tracks/999999/artwork") { bearerAuth(token) }.status.value)

                val partialStream = client.get("/api/v1/tracks/$trackId/stream") {
                    playerAuth(token, tokenPlayer)
                    headers.append("Range", "bytes=2-5")
                }
                assertEquals(206, partialStream.status.value)
                assertEquals("bytes 2-5/26", partialStream.headers["Content-Range"])
                assertTrue("t a ".toByteArray().contentEquals(partialStream.bodyAsBytes()))

                val invalidRange = client.get("/api/v1/tracks/$trackId/stream") {
                    playerAuth(token, tokenPlayer)
                    headers.append("Range", "bytes=999-")
                }
                assertEquals(416, invalidRange.status.value)
                assertEquals("bytes */26", invalidRange.headers["Content-Range"])
                val missingStream = client.get("/api/v1/tracks/999999/stream") { playerAuth(token, tokenPlayer) }
                assertEquals(404, missingStream.status.value)

                Files.delete(musicRoot.resolve("01 - First Track.mp3"))
                runtime.coreDataSource.connection.use { connection ->
                    connection.prepareStatement("UPDATE media_file SET present = false WHERE path = ? AND folder_id = ?").use { statement ->
                        statement.setString(1, "01 - First Track.mp3")
                        statement.setInt(2, libraryId)
                        assertEquals(1, statement.executeUpdate())
                    }
                }
                val rescan = client.post("/api/v1/admin/libraries/$libraryId/scan") { bearerAuth(token) }
                assertEquals(202, rescan.status.value)
                for (attempt in 0 until 100) {
                    val status = client.get("/api/v1/admin/libraries/$libraryId/scan") { bearerAuth(token) }
                    state = mapper.readTree(status.bodyAsText()).get("state").asText()
                    if (state == "COMPLETED" || state == "FAILED") break
                    delay(25)
                }
                assertEquals("COMPLETED", state)
                val emptyCatalog = client.get("/api/v1/tracks?libraryId=$libraryId") { bearerAuth(token) }
                assertEquals(0, mapper.readTree(emptyCatalog.bodyAsText()).get("count").asInt())
                assertEquals(0, mapper.readTree(emptyCatalog.bodyAsText()).get("total").asInt())
                }
            }
        } finally {
            runtime.close()
        }
    }
    private fun anyTranscodingParameters(): TranscodingService.Parameters =
        org.mockito.ArgumentMatchers.any(TranscodingService.Parameters::class.java)
            ?: TranscodingService.Parameters(su.nnedition.kord.domain.MediaFile(), null)

    private suspend fun assertAlbumartJpegServed(
        client: io.ktor.client.HttpClient,
        token: String,
        trackId: Long,
        musicRoot: Path,
    ) {
        val albumArtPath = musicRoot.resolve("albumart.jpg")
        val albumArtBytes = ByteArrayOutputStream().use { output ->
            ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "jpg", output)
            output.toByteArray()
        }
        Files.write(albumArtPath, albumArtBytes)
        try {
            val response = client.get("/api/v1/tracks/$trackId/artwork") { bearerAuth(token) }
            assertEquals(200, response.status.value)
            assertEquals("image/jpeg", response.headers["Content-Type"]?.substringBefore(';'))
            assertTrue(albumArtBytes.contentEquals(response.bodyAsBytes()))
        } finally {
            Files.deleteIfExists(albumArtPath)
        }
    }

    private suspend fun assertDisconnectStopsTranscoder(
        encodedUrl: String,
        token: String,
        auth: LocalAuthService,
        scanService: LibraryScanService,
        mediaCatalogService: su.nnedition.kord.service.MediaCatalogService,
        mediaFiles: MediaFileService,
        transcoding: TranscodingService,
    ) {
        if (!Files.isExecutable(Path.of("/usr/bin/tail"))) return
        val opened = kotlinx.coroutines.CompletableDeferred<su.nnedition.kord.io.TranscodeInputStream>()
        org.mockito.Mockito.doAnswer {
            su.nnedition.kord.io.TranscodeInputStream(
                ProcessBuilder("/usr/bin/tail", "-f", "/dev/null"), null, null,
            ).also { opened.complete(it) }
        }.`when`(transcoding).openTranscodedInputStream(anyTranscodingParameters())
        val server = io.ktor.server.engine.embeddedServer(io.ktor.server.netty.Netty, host = "127.0.0.1", port = 0) {
            val api = ApiContext(
                accounts = AccountServices(auth = auth),
                library = LibraryServices(files = mediaFiles, scans = scanService),
                catalog = CatalogServices(media = mediaCatalogService),
                playback = PlaybackServices(transcoding = transcoding),
            )
            configureApiRouting(api)
        }.start(wait = false)
        var blocked: su.nnedition.kord.io.TranscodeInputStream? = null
        try {
            val port = server.engine.resolvedConnectors().first().port
            java.net.Socket("127.0.0.1", port).use { socket ->
                socket.getOutputStream().write(("GET $encodedUrl HTTP/1.1\r\nHost: localhost\r\n" +
                    "Authorization: Bearer $token\r\nX-Player-Id: ${auth.testPlayer(token)}\r\nConnection: close\r\n\r\n").toByteArray())
                socket.getOutputStream().flush()
                blocked = kotlinx.coroutines.withTimeout(5_000) { opened.await() }
            }
            val stopped = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                blocked!!.process!!.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)
            }
            assertTrue(stopped, "Closing HTTP connection must terminate a blocked transcoder")
        } finally {
            blocked?.close()
            server.stop(0, 1_000)
        }
    }

}
