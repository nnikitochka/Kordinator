package su.nnedition.kord.ktor

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.dao.user.FavoriteDao
import su.nnedition.kord.dao.bookmark.MediaBookmarkDao
import su.nnedition.kord.dao.catalog.CatalogQueries
import su.nnedition.kord.repository.catalog.CatalogRepository
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.CatalogServices
import su.nnedition.kord.api.services.LibraryServices
import su.nnedition.kord.api.services.PlaybackServices
import su.nnedition.kord.api.services.UserMediaServices
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.model.ReleaseDate
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.FavoriteService
import su.nnedition.kord.service.MediaCatalogService
import su.nnedition.kord.service.TrackBookmarkService
import su.nnedition.kord.service.lastfm.LastFmService
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MultiArtistCatalogApiTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun `track collaborators are exposed individually while album credits own the discography`() {
        val music = Files.createDirectory(home.resolve("music"))
        ApiRuntimeFixture(home.resolve("runtime"), music, "multi_artist_${home.fileName}").use { runtime ->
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

            val repository: CatalogRepository = CatalogQueries(dataSource, dataSource)
            val catalog = MediaCatalogService(repository)
            val (items, total) = catalog.artistPage(libraryId.toLong(), 100, 0)
            val summaries = items.associateBy { it.name }
            assertEquals(3L, total)
            val (partial, partialTotal) = catalog.artistPage(libraryId.toLong(), 1, 1)
            assertEquals(items.drop(1).take(1), partial)
            assertEquals(total, partialTotal)
            assertEquals(emptyList(), catalog.artistPage(libraryId.toLong(), 100, 0, emptySet()).first)
            assertEquals(1L, summaries.getValue("Guest; with punctuation").trackCount)
            assertEquals(0L, summaries.getValue("Guest; with punctuation").albumCount)
            assertEquals(0L, summaries.getValue("Album Owner").trackCount)
            assertEquals(1L, summaries.getValue("Album Owner").albumCount)
            assertEquals(1, catalog.tracksForArtist(summaries.getValue("Guest; with punctuation").id).size)
            assertEquals(1L, catalog.countTracks(libraryId.toLong(), "Guest; with punctuation"))
            assertTrue(catalog.tracksForArtist(summaries.getValue("Album Owner").id).isEmpty())
            assertEquals(2, catalog.tracksForAlbumOwner(summaries.getValue("Album Owner").id).size)

            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            val token = auth.login("admin", "a strong password for tests")!!.token
            val admin = requireNotNull(auth.authenticate(token))
            val favorites = FavoriteService(FavoriteDao(dataSource), catalog)
            val bookmarks = TrackBookmarkService(MediaBookmarkDao(dataSource), catalog)
            val firstId = requireNotNull(first.id).toLong()
            val albumId = requireNotNull(catalog.track(firstId)?.albumId)
            assertTrue(favorites.set(admin.id, firstId, true))
            assertTrue(favorites.setAlbum(admin.id, albumId, true))
            assertTrue(bookmarks.set(admin.id, firstId, 200, null))

            val restrictedId = auth.createUser("restricted", "a strong password for tests")
            assertTrue(auth.setAllowedLibraries(restrictedId, setOf(libraryId.toLong())))
            val restrictedToken = auth.login("restricted", "a strong password for tests")!!.token

            val hiddenLibrary = MusicFolder(
                Files.createDirectory(home.resolve("hidden")), "Hidden", MusicFolder.Type.MEDIA, true, Instant.now(),
            )
            runtime.mediaFolderService.createMusicFolder(hiddenLibrary)
            val hiddenLibraryId = requireNotNull(hiddenLibrary.id)
            val hidden = track(hiddenLibraryId, "1.mp3", "Guest; with punctuation", listOf("Guest; with punctuation"))
            dao.createOrUpdateMediaFile(hidden) { }
            val hiddenId = requireNotNull(hidden.id).toLong()
            val selected = setOf(libraryId.toLong())
            assertEquals(listOf(firstId, firstId), repository.tracksByCoreIds(listOf(firstId, hiddenId, firstId), selected).map { it.id })
            assertTrue(repository.tracksByCoreIds(listOf(firstId, hiddenId), emptySet()).isEmpty())
            assertEquals(setOf(firstId, hiddenId), repository.tracksByCoreIds(listOf(firstId, hiddenId), null).map { it.id }.toSet())

            val recommendations = Mockito.mock(LastFmService::class.java)
            Mockito.`when`(recommendations.getSimilarTrackIds(
                Mockito.anyString(), Mockito.anyList(), Mockito.anyInt(), Mockito.anyList(),
            )).thenAnswer { call ->
                assertEquals("Guest; with punctuation", call.getArgument<String>(0))
                assertEquals(listOf(firstId), call.getArgument<List<Long>>(1))
                assertEquals(listOf(libraryId), call.getArgument<List<MusicFolder>>(3).map { it.id })
                listOf(hiddenId, firstId)
            }
            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        library = LibraryServices(folders = runtime.mediaFolderService),
                        catalog = CatalogServices(media = catalog, topSongs = recommendations),
                        collection = UserMediaServices(favorites = favorites),
                        playback = PlaybackServices(bookmarks = bookmarks),
                    )
                    configureApiRouting(api)
                }
                val mapper = jacksonObjectMapper()
                val guestId = summaries.getValue("Guest; with punctuation").id
                val details = client.get("/api/v1/artists/$guestId") { bearerAuth(token) }
                assertEquals(200, details.status.value, details.bodyAsText())
                val json = mapper.readTree(details.bodyAsText())
                assertEquals(guestId.toString(), json["id"].asText())
                assertEquals(listOf(summaries.getValue("Lead").id, guestId), json["tracks"][0]["artistIds"].map { it.asLong() })
                assertEquals(summaries.getValue("Album Owner").id, json["tracks"][0]["albumArtistId"].asLong())
                assertTrue(json["albums"].isEmpty)
                assertEquals(1, json["tracks"].size())
                assertEquals(listOf("Lead", "Guest; with punctuation"),
                    json["tracks"][0]["artists"].map { it.asText() })

                val ownerId = summaries.getValue("Album Owner").id
                val owner = client.get("/api/v1/artists/$ownerId") { bearerAuth(token) }
                assertEquals(200, owner.status.value, owner.bodyAsText())
                val ownerJson = mapper.readTree(owner.bodyAsText())
                assertTrue(ownerJson["tracks"].isEmpty)
                assertEquals(listOf("Owned Album"), ownerJson["albums"].map { it["name"].asText() })

                val favoriteTracks = client.get("/api/v1/favorites/tracks") { bearerAuth(token) }
                assertEquals(200, favoriteTracks.status.value, favoriteTracks.bodyAsText())
                assertEquals(json["tracks"][0], mapper.readTree(favoriteTracks.bodyAsText())["items"][0])
                val bookmarkList = client.get("/api/v1/me/bookmarks") { bearerAuth(token) }
                assertEquals(200, bookmarkList.status.value, bookmarkList.bodyAsText())
                assertEquals(json["tracks"][0], mapper.readTree(bookmarkList.bodyAsText())["items"][0]["track"])
                val favoriteAlbums = client.get("/api/v1/favorites/albums") { bearerAuth(token) }
                assertEquals(200, favoriteAlbums.status.value, favoriteAlbums.bodyAsText())
                assertEquals("2025-06-12", mapper.readTree(favoriteAlbums.bodyAsText())["items"][0]["releaseDate"].asText())

                val similar = client.get("/api/v1/artists/$guestId/similar-tracks?count=2") { bearerAuth(restrictedToken) }
                assertEquals(200, similar.status.value, similar.bodyAsText())
                assertEquals(listOf(firstId), mapper.readTree(similar.bodyAsText())["items"].map { it["id"].asLong() })
                val hiddenArtist = catalog.track(hiddenId)!!.artistIds.single()
                assertTrue(hiddenArtist != guestId)
                assertEquals(404, client.get("/api/v1/artists/$hiddenArtist") { bearerAuth(restrictedToken) }.status.value)
                assertEquals(404, client.get("/api/v1/artists/$hiddenArtist/top-tracks") { bearerAuth(restrictedToken) }.status.value)
                assertEquals(400, client.get("/api/v1/artists/$libraryId.R3Vlc3Q") { bearerAuth(token) }.status.value)
                assertEquals(404, client.get("/api/v1/artists/$hiddenArtist/similar-tracks") {
                    bearerAuth(restrictedToken)
                }.status.value)
                assertTrue(auth.setAllowedLibraries(restrictedId, emptySet()))
                assertEquals(404, client.get("/api/v1/artists/$guestId/similar-tracks") {
                    bearerAuth(restrictedToken)
                }.status.value)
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
            year = 2025
            releaseDate = ReleaseDate(2025, 6, 12)
            duration = 180.0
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
