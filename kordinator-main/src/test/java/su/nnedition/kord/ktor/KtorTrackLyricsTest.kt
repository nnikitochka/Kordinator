package su.nnedition.kord.ktor

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.databind.JsonNode
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.dao.library.LibraryScanDao
import su.nnedition.kord.dao.catalog.CatalogQueries
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.CatalogServices
import su.nnedition.kord.api.services.LibraryServices
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.ConfigurationPropertiesService
import su.nnedition.kord.service.KtorCoreMediaCatalogService
import su.nnedition.kord.dao.lyrics.LyricsMetadataDao
import su.nnedition.kord.service.lyrics.LyricsSearchService
import su.nnedition.kord.service.lyrics.TrackLyricsService
import su.nnedition.kord.service.library.scan.LibraryScanService
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class KtorTrackLyricsTest {
    @TempDir
    lateinit var home: Path

    private var oldHome: String? = null

    @BeforeEach
    fun setHome() {
        oldHome = System.setProperty("kordinator.home", home.resolve("runtime").toString())
        ConfigurationPropertiesService.reset()
    }

    @AfterEach
    fun restoreHome() {
        if (oldHome == null) System.clearProperty("kordinator.home") else System.setProperty("kordinator.home", oldHome)
    }

    @Test
    fun scansAndServesLrcSidecarsSearchesThemAndRefreshesChangesWithoutChangingAudio() {
        val music = Files.createDirectory(home.resolve("music"))
        val audioFiles = listOf("one.mp3", "two.mp3", "three.mp3").associateWith { name ->
            Files.copy(Paths.get("src/test/resources/MEDIAS/piano.mp3"), music.resolve(name))
        }
        val sidecars = mapOf(
            "one.mp3" to "[offset:250]\n[00:01.20]shared opening\n[00:02.30]one ending\n",
            "two.mp3" to "[offset:-75]\n[00:03.40]shared middle\n",
            "three.mp3" to "[00:04.50]shared finale\n",
        ).mapValues { (audioName, lyrics) ->
            Files.writeString(music.resolve(audioName.substringBeforeLast('.') + ".lrc"), lyrics)
        }

        KtorRuntimeFixture(home.resolve("runtime"), music, "track_lyrics_${home.fileName}").use { runtime ->
            val dataSource = runtime.coreDataSource
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            val token = auth.login("admin", "a strong password for tests")!!.token
            val restrictedUserId = auth.createUser("lyrics-listener", "lyrics listener password")
            val restrictedToken = auth.login("lyrics-listener", "lyrics listener password")!!.token
            assertTrue(auth.setAllowedLibraries(restrictedUserId, emptySet()))
            val folder = runtime.mediaFolderService.getAllMusicFolders(true, true).single()
            val mediaServices = createRealMediaServices(runtime)
            val scans = LibraryScanService(
                LibraryScanDao(dataSource),
                runtime.mediaFolderService,
                mediaServices.mediaFileService,
                mediaServices.mediaScannerService,
            )
            fun scan() {
                val job = scans.enqueue(folder.id!!.toLong())
                scans.run(job.id)
                assertEquals("COMPLETED", scans.latestScan(folder.id!!.toLong())?.state)
            }
            scan()

            val catalog = KtorCoreMediaCatalogService(CatalogQueries(dataSource, dataSource))
            val metadata = LyricsMetadataDao(dataSource)
            val trackLyrics = TrackLyricsService(
                catalog,
                runtime.mediaFolderService,
                metadata,
                LyricsSearchService(runtime.runtime.createAnalyzerFactory(), runtime.runtime.createIndexManager()),
            )
            val ids = audioFiles.keys.associateWith { name ->
                mediaServices.mediaFileService.getMediaFile(Paths.get(name), folder, false)!!.id!!.toLong()
            }
            val originalAudioHashes = audioFiles.mapValues { sha256(it.value) }
            val mapper = jacksonObjectMapper()

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        library = LibraryServices(folders = runtime.mediaFolderService),
                        catalog = CatalogServices(media = catalog, lyrics = trackLyrics),
                    )
                    configureApiRouting(api)
                }

                val lyricsResponse = client.get("/api/v1/tracks/${ids.getValue("one.mp3")}/lyrics") {
                    bearerAuth(token)
                }
                assertEquals(200, lyricsResponse.status.value, lyricsResponse.bodyAsText())
                val firstLyrics = mapper.readTree(lyricsResponse.bodyAsText())
                assertEquals(250, firstLyrics["offsetMillis"].asInt())
                assertEquals(2, firstLyrics["lines"].size())
                assertEquals(1200, firstLyrics["lines"][0]["startMs"].asInt())
                assertEquals("shared opening", firstLyrics["lines"][0]["text"].asText())

                suspend fun lyricSearch(offset: Int): JsonNode {
                    val response = client.get("/api/v1/search?query=shared&scope=lyrics&limit=2&offset=$offset") {
                        bearerAuth(token)
                    }
                    assertEquals(200, response.status.value, response.bodyAsText())
                    return mapper.readTree(response.bodyAsText())
                }
                val firstPage = lyricSearch(0)
                assertEquals("shared", firstPage["query"].asText())
                assertEquals(3, firstPage["totalHits"].asInt())
                assertEquals(2, firstPage["tracks"].size())
                val secondPage = lyricSearch(2)
                assertEquals(1, secondPage["tracks"].size())
                assertTrue(
                    (firstPage["tracks"].map { it["id"].asLong() } + secondPage["tracks"].map { it["id"].asLong() })
                        .toSet().containsAll(ids.values),
                )

                val hiddenSearch = client.get("/api/v1/search?query=shared&scope=lyrics") {
                    bearerAuth(restrictedToken)
                }
                assertEquals(200, hiddenSearch.status.value, hiddenSearch.bodyAsText())
                assertEquals(0, mapper.readTree(hiddenSearch.bodyAsText())["totalHits"].asInt())
                val hiddenLyrics = client.get("/api/v1/tracks/${ids.getValue("one.mp3")}/lyrics") {
                    bearerAuth(restrictedToken)
                }
                assertEquals(404, hiddenLyrics.status.value)

                val beforeEdit = client.get("/api/v1/tracks/${ids.getValue("two.mp3")}/lyrics") {
                    bearerAuth(token)
                }
                assertEquals(200, beforeEdit.status.value)
            }

            runtime.coreDataSource.connection.use { connection ->
                connection.prepareStatement(
                    "SELECT sidecar_modified, sidecar_size FROM track_lyrics WHERE media_file_id = ?",
                ).use { statement ->
                    val trackId = ids.getValue("one.mp3").toInt()
                    statement.setInt(1, trackId)
                    statement.executeQuery().use { rows ->
                        assertTrue(rows.next())
                        assertEquals(Files.getLastModifiedTime(sidecars.getValue("one.mp3")).toMillis(), rows.getLong(1))
                        assertEquals(Files.size(sidecars.getValue("one.mp3")), rows.getLong(2))
                        assertFalse(rows.next())
                    }
                }
                connection.createStatement().use { statement ->
                    statement.executeQuery("SELECT * FROM track_lyrics").use { rows ->
                        assertEquals(3, rows.metaData.columnCount)
                    }
                }
            }

            val changedSidecar = sidecars.getValue("one.mp3")
            val oldModifiedAt = Files.getLastModifiedTime(changedSidecar).toMillis()
            Files.writeString(changedSidecar, "[offset:900]\n[00:05.67]shared revised\n")
            Files.setLastModifiedTime(changedSidecar, FileTime.fromMillis(oldModifiedAt + 5_000))
            Files.delete(sidecars.getValue("three.mp3"))
            scan()

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        library = LibraryServices(folders = runtime.mediaFolderService),
                        catalog = CatalogServices(media = catalog, lyrics = trackLyrics),
                    )
                    configureApiRouting(api)
                }
                val refreshed = client.get("/api/v1/tracks/${ids.getValue("one.mp3")}/lyrics") { bearerAuth(token) }
                assertEquals(200, refreshed.status.value, refreshed.bodyAsText())
                val refreshedLyrics = mapper.readTree(refreshed.bodyAsText())
                assertEquals(900, refreshedLyrics["offsetMillis"].asInt())
                assertEquals(5670, refreshedLyrics["lines"][0]["startMs"].asInt())
                assertEquals("shared revised", refreshedLyrics["lines"][0]["text"].asText())
                val deletedLyrics = client.get("/api/v1/tracks/${ids.getValue("three.mp3")}/lyrics") {
                    bearerAuth(token)
                }
                assertEquals(404, deletedLyrics.status.value)
                val search = client.get("/api/v1/search?query=shared&scope=lyrics") { bearerAuth(token) }
                assertEquals(200, search.status.value, search.bodyAsText())
                assertEquals(2, mapper.readTree(search.bodyAsText())["totalHits"].asInt())
            }

            runtime.coreDataSource.connection.use { connection ->
                connection.prepareStatement("SELECT COUNT(*) FROM track_lyrics").use { statement ->
                    statement.executeQuery().use { rows ->
                        assertTrue(rows.next())
                        assertEquals(2, rows.getInt(1))
                    }
                }
                connection.prepareStatement("SELECT sidecar_modified, sidecar_size FROM track_lyrics WHERE media_file_id = ?")
                    .use { statement ->
                        statement.setInt(1, ids.getValue("one.mp3").toInt())
                        statement.executeQuery().use { rows ->
                            assertTrue(rows.next())
                            assertEquals(Files.getLastModifiedTime(changedSidecar).toMillis(), rows.getLong(1))
                            assertEquals(Files.size(changedSidecar), rows.getLong(2))
                        }
                    }
            }
            audioFiles.forEach { (name, file) ->
                assertNotNull(originalAudioHashes[name])
                assertEquals(originalAudioHashes.getValue(name), sha256(file))
            }
        }
    }

    private fun sha256(path: Path): String = MessageDigest.getInstance("SHA-256")
        .digest(Files.readAllBytes(path))
        .joinToString("") { "%02x".format(it) }
}
