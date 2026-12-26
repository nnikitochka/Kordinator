package su.nnedition.kord.ktor

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.CatalogServices
import su.nnedition.kord.api.services.UserMediaServices
import su.nnedition.kord.dao.LeafAccountRepositoryFixture
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.dao.catalog.CatalogQueries
import su.nnedition.kord.dao.user.CatalogPreferenceMigration
import su.nnedition.kord.dao.user.FavoriteDao
import su.nnedition.kord.dao.user.UserRatingDao
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.model.ReleaseDate
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.runtime.RuntimeLiquibaseMigrator
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.FavoriteService
import su.nnedition.kord.service.MediaCatalogService
import su.nnedition.kord.service.UserRatingService
import su.nnedition.kord.util.MusicFolderTestData

class AlbumIdentityTest {
    @TempDir lateinit var home: Path

    @Test
    fun sameTitleHasIndependentDetailsDatesFavoritesAndRatings() = fixture().use { runtime ->
        val source = runtime.coreDataSource
        KordinatorDatabase.migrate(source)
        val catalog = MediaCatalogService(CatalogQueries(source, source))
        val first = runtime.add("one", "First", "  ", 2020)
        val second = runtime.add("two", "Guest", "Second", 2024)
        val third = runtime.add("three", "Another guest", "Second", 2024)
        val dao = runtime.runtime.createPersistenceGraph().daos.mediaFileDao
        fun id(file: MediaFile) = requireNotNull(catalog.track(file.id!!.toLong())?.albumId)
        val a = id(first)
        val b = id(second)
        assertNotEquals(a, b)
        assertEquals(b, id(third))
        assertEquals(2L, catalog.countAlbums(null))
        val genre = catalog.genres(null, ";").single()
        assertEquals(3, genre.trackCount)
        assertEquals(2, genre.albumCount)
        assertTrue(catalog.genres(emptySet(), ";").isEmpty())
        assertEquals(listOf(a, b).sorted(), (0..1).map { catalog.albums(null, 1, it).single().id })
        assertEquals(listOf(b), catalog.albums(null, 10, 0, fromYear = 2024, toYear = 2024).map { it.id })
        assertEquals(listOf(first.id), dao.getSongsForAlbum(a.toInt()).map { it.id })
        dao.createOrUpdateMediaFile(first) {}
        assertEquals(a, id(first))
        assertNull(catalog.album(b, emptySet()))

        val auth = LocalAuthService(LocalAuthDao(source))
        auth.createInitialAdmin("admin", "a strong password for tests")
        val token = auth.login("admin", "a strong password for tests")!!.token
        testApplication {
            application {
                configureApiRouting(ApiContext(
                    accounts = AccountServices(auth = auth),
                    catalog = CatalogServices(media = catalog),
                    collection = UserMediaServices(
                        favorites = FavoriteService(FavoriteDao(source), catalog),
                        ratings = UserRatingService(UserRatingDao(source), catalog),
                    ),
                ))
            }
            val mapper = jacksonObjectMapper()
            suspend fun read(path: String) = client.get("/api/v1/$path") { bearerAuth(token) }.let {
                assertEquals(200, it.status.value, it.bodyAsText())
                mapper.readTree(it.bodyAsText())
            }
            val albums = read("albums")["items"]
            assertEquals(setOf(a, b), albums.map { it["id"].asLong() }.toSet())
            assertEquals("2020", read("albums/$a")["releaseDate"].asText())
            val details = read("albums/$b")
            assertEquals("Second", details["artist"].asText())
            assertEquals("2024", details["releaseDate"].asText())
            assertEquals(listOf(b, b), details["tracks"].map { it["albumId"].asLong() })
            assertEquals(204, client.put("/api/v1/albums/$a/favorite") { bearerAuth(token) }.status.value)
            assertEquals(204, client.put("/api/v1/albums/$b/rating") {
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody("""{"rating":5}""")
            }.status.value)
            assertEquals(a, read("favorites/albums")["items"].single()["id"].asLong())
            assertEquals(5, read("albums/$b/rating")["rating"].asInt())
            assertTrue(read("albums/$a/rating")["rating"].isNull)
            assertEquals(b, read("albums?sort=highest-rated")["items"].first()["id"].asLong())
        }
        first.albumArtist = "Second"
        dao.createOrUpdateMediaFile(first) {}
        assertEquals(b, id(first))
        assertNull(catalog.album(a))
        first.albumName = null
        dao.createOrUpdateMediaFile(first) {}
        assertNull(catalog.track(first.id!!.toLong())?.albumId)
    }

    @Test
    fun backfillPreservesIdsAndQuarantinesAmbiguousAndMissingNamesAcrossRestarts() = fixture().use { runtime ->
        val source = runtime.coreDataSource
        val unique = runtime.add("solo", "Solo", null, 2019, "Unique")
        val library = unique.folderId!!
        val first = runtime.add("one", "First", null, 2020)
        val second = runtime.add("two", "Guest", "Second", 2024)
        val catalog = MediaCatalogService(CatalogQueries(source, source))
        fun id(file: MediaFile) = requireNotNull(catalog.track(file.id!!.toLong())?.albumId)
        val preserved = id(unique)
        source.connection.use { connection ->
            connection.createStatement().use { sql ->
                // Повторяем миграцию данных на заполненном каталоге с одной недостающей записью album.
                sql.executeUpdate("UPDATE media_file SET album_id = NULL")
                sql.executeUpdate("DELETE FROM album WHERE artist = 'Second'")
                assertEquals(1, sql.executeUpdate("DELETE FROM databasechangelog WHERE id = 'link-existing-album-tracks'"))
            }
        }
        RuntimeLiquibaseMigrator.update(runtime.runtime.configuration, source)
        assertEquals(preserved, id(unique))
        assertNotEquals(id(first), id(second))

        LeafAccountRepositoryFixture().use { accounts ->
            val owner = accounts.owner
            accounts.source.connection.use { connection ->
                connection.createStatement().use { sql ->
                    for (name in listOf("Live", "Unique", "Missing")) {
                        val values = "$owner, $library, '$name'"
                        sql.executeUpdate("INSERT INTO legacy_album_rating (user_id, library_id, album_name, rating, updated_at) " +
                            "VALUES ($values, 4, TIMESTAMP '2020-01-02 00:00:00')")
                        sql.executeUpdate("INSERT INTO legacy_favorite_album (user_id, library_id, album_name, created_at) " +
                            "VALUES ($values, TIMESTAMP '2020-01-02 00:00:00')")
                    }
                }
            }
            val migration = CatalogPreferenceMigration(source, accounts.source)
            migration.migrate()
            source.connection.use { it.createStatement().use { sql -> sql.executeUpdate("DELETE FROM media_file WHERE id = " + second.id) } }
            migration.migrate()
            assertEquals(listOf(preserved), FavoriteDao(accounts.source).albumIds(owner))
            assertEquals(4, UserRatingDao(accounts.source).getAlbum(owner, preserved))
            assertNull(UserRatingDao(accounts.source).getAlbum(owner, id(first)))
            accounts.source.connection.use { connection ->
                connection.createStatement().use { sql ->
                    for (table in listOf("legacy_album_rating", "legacy_favorite_album")) {
                        sql.executeQuery("SELECT album_name FROM $table WHERE unresolved ORDER BY album_name").use { rows ->
                            assertEquals(listOf("Live", "Missing"), buildList { while (rows.next()) add(rows.getString(1)) })
                        }
                    }
                    sql.executeQuery("SELECT updated_at FROM album_rating").use { rows ->
                        assertTrue(rows.next())
                        assertEquals("2020-01-02", rows.getDate(1).toString())
                    }
                }
            }
        }
    }

    @Test
    fun rescanKeepsIdsAndCountsForIdenticalTagsInDifferentLibraries() = fixture().useWithSettingsHome { runtime ->
        val other = Files.createDirectory(home.resolve("other"))
        runtime.mediaFolderService.createMusicFolder(MusicFolder(other, "Other", MusicFolder.Type.MEDIA, true, Instant.now()))
        val sample = MusicFolderTestData.resolveMusic3FolderPath().resolve("TestAlbum/01 - Aria.flac")
        for (root in listOf(home.resolve("music"), other)) {
            val album = Files.createDirectory(root.resolve("TestAlbum"))
            repeat(3) { Files.copy(sample, album.resolve("$it.flac")) }
        }
        val scanner = createRealMediaServices(runtime).mediaScannerService
        val daos = runtime.runtime.createPersistenceGraph().daos
        val catalog = MediaCatalogService(CatalogQueries(runtime.coreDataSource, runtime.coreDataSource))
        fun scan(): Map<Long, Pair<Long, Long>> {
            scanner.startOrJoinScan(automatic = false).completion.get(30, TimeUnit.SECONDS)
            val albums = catalog.albums(null, 10, 0)
            assertEquals(2, albums.size)
            assertEquals(2, albums.map { it.id }.distinct().size)
            for (album in albums) {
                val stored = requireNotNull(daos.albumDao.getAlbum(album.id.toInt()))
                assertTrue(stored.isPresent)
                assertEquals(3, stored.songCount)
                assertEquals(3L, album.trackCount)
                assertEquals(album.libraryId, stored.folderId?.toLong())
                assertEquals("TestAlbum", album.name)
                assertEquals("TestArtist", album.artist)
            }
            val artists = catalog.artistPage(null, 10, 0).first
            assertEquals(2, artists.size)
            assertEquals(2, artists.map { it.id }.distinct().size)
            for (artist in artists) {
                val album = albums.single { it.libraryId == artist.libraryId }
                assertEquals(artist.id, album.artistId)
                assertEquals(1, daos.artistDao.getArtist(artist.id.toInt())?.albumCount)
                assertEquals(3L, artist.trackCount)
            }
            return albums.associate { it.libraryId to (it.id to requireNotNull(it.artistId)) }
        }
        assertEquals(scan(), scan())
    }

    private fun fixture() = ApiRuntimeFixture(home.resolve("runtime"), Files.createDirectory(home.resolve("music")), "albums_${home.fileName}")

    private fun ApiRuntimeFixture.add(
        path: String, artist: String, owner: String?, year: Int, album: String = "Live",
    ): MediaFile {
        val folder = mediaFolderService.getAllMusicFolders(true, true).single()
        val file = MediaFile().apply {
            this.path = "$path.mp3"
            folderId = folder.id
            mediaType = MediaFile.MediaType.MUSIC
            this.artist = artist
            albumArtist = owner
            albumName = album
            genre = "Rock"
            releaseDate = ReleaseDate.fromYear(year)
            parentPath = ""
            created = Instant.now()
            changed = created
            lastScanned = created
            childrenLastUpdated = created
            present = true
        }
        runtime.createPersistenceGraph().daos.mediaFileDao.createOrUpdateMediaFile(file) {}
        return file
    }
}
