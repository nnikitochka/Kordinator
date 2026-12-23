package su.nnedition.kord.ktor

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.support.kordinatorCatalogId
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.KtorCoreMediaCatalogService
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KtorMultiValueArtistsTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun `track collaborators are exposed individually while album credits own the discography`() {
        val music = Files.createDirectory(home.resolve("music"))
        KtorRuntimeFixture(home.resolve("runtime"), music, "multi_artist_${home.fileName}").use { runtime ->
            val dataSource = runtime.coreDataSource
            KordinatorDatabase.migrate(dataSource)
            val libraryId = runtime.mediaFolderService.getAllMusicFolders(true, true).single().id!!
            val dao = runtime.runtime.createPersistenceGraph().daos.mediaFileDao
            val first = track(libraryId, "1.mp3", "Lead", listOf("Lead", "Guest; with punctuation"))
            val second = track(libraryId, "2.mp3", "Lead", listOf("Lead"))
            dao.createOrUpdateMediaFile(first) { }
            dao.createOrUpdateMediaFile(second) { }

            val restored = dao.getMediaFile(first.id!!)!!
            assertEquals(listOf("Lead", "Guest; with punctuation"), restored.artists)

            val catalog = KtorCoreMediaCatalogService(dataSource, dataSource)
            val summaries = catalog.artists(libraryId.toLong(), 100, 0).associateBy { it.name }
            assertEquals(1L, summaries.getValue("Guest; with punctuation").trackCount)
            assertEquals(0L, summaries.getValue("Guest; with punctuation").albumCount)
            assertEquals(0L, summaries.getValue("Album Owner").trackCount)
            assertEquals(1L, summaries.getValue("Album Owner").albumCount)
            assertEquals(1, catalog.tracksForArtist(libraryId.toLong(), "Guest; with punctuation").size)
            assertEquals(1L, catalog.countTracks(libraryId.toLong(), "Guest; with punctuation"))
            assertTrue(catalog.tracksForArtist(libraryId.toLong(), "Album Owner").isEmpty())
            assertEquals(2, catalog.tracksForAlbumOwner(libraryId.toLong(), "Album Owner").size)

            val auth = LocalAuthService(dataSource)
            auth.createInitialAdmin("admin", "a strong password for tests")
            val token = auth.login("admin", "a strong password for tests")!!.token
            testApplication {
                application { configureApiRouting(authService = auth, mediaCatalogService = catalog) }
                val mapper = jacksonObjectMapper()
                val guestId = kordinatorCatalogId(libraryId.toLong(), "Guest; with punctuation")
                val details = client.get("/api/v1/artists/$guestId") { bearerAuth(token) }
                assertEquals(200, details.status.value, details.bodyAsText())
                val json = mapper.readTree(details.bodyAsText())
                assertTrue(json["albums"].isEmpty)
                assertEquals(1, json["tracks"].size())
                assertEquals(listOf("Lead", "Guest; with punctuation"),
                    json["tracks"][0]["artists"].map { it.asText() })

                val ownerId = kordinatorCatalogId(libraryId.toLong(), "Album Owner")
                val owner = client.get("/api/v1/artists/$ownerId") { bearerAuth(token) }
                assertEquals(200, owner.status.value, owner.bodyAsText())
                val ownerJson = mapper.readTree(owner.bodyAsText())
                assertTrue(ownerJson["tracks"].isEmpty)
                assertEquals(listOf("Owned Album"), ownerJson["albums"].map { it["name"].asText() })
            }
        }
    }

    private fun track(libraryId: Int, path: String, artist: String, artists: List<String>): MediaFile {
        val now = Instant.now()
        return MediaFile().apply {
            this.path = path
            folderId = libraryId
            mediaType = MediaFile.MediaType.MUSIC
            title = path
            this.artist = artist
            this.artists = artists
            albumArtist = "Album Owner"
            albumName = "Owned Album"
            duration = 1.0
            fileSize = 1
            parentPath = "Owned Album"
            created = now
            changed = now
            lastScanned = now
            childrenLastUpdated = now
            present = true
        }
    }
}
