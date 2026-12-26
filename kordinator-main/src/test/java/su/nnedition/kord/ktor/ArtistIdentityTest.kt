package su.nnedition.kord.ktor

import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.dao.LeafAccountRepositoryFixture
import su.nnedition.kord.dao.catalog.CatalogQueries
import su.nnedition.kord.dao.user.CatalogPreferenceMigration
import su.nnedition.kord.dao.user.FavoriteDao
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.runtime.RuntimeLiquibaseMigrator
import su.nnedition.kord.service.FavoriteService
import su.nnedition.kord.service.MediaCatalogService

class ArtistIdentityTest {
    @TempDir lateinit var home: Path

    @Test
    fun migrationKeepsIdsAndMatchesGuestFavoritesByLibrary() = fixture().use { runtime ->
        val source = runtime.coreDataSource
        val catalog = MediaCatalogService(CatalogQueries(source, source))
        val folders = runtime.mediaFolderService
        val first = folders.getAllMusicFolders(true, true).single()
        val second = MusicFolder(Files.createDirectory(home.resolve("other")), "Other", MusicFolder.Type.MEDIA, true, Instant.now())
        folders.createMusicFolder(second)
        val track = runtime.add(first)
        val other = runtime.add(second)
        fun indexed(file: MediaFile) = requireNotNull(catalog.track(file.id!!.toLong()))
        val ownerId = requireNotNull(indexed(track).albumArtistId)
        source.connection.use { connection ->
            connection.createStatement().use { sql ->
                // Старая схема хранила только одного владельца альбома на обе библиотеки.
                sql.executeUpdate("DELETE FROM media_file_artist")
                sql.executeUpdate("DELETE FROM artist WHERE id <> $ownerId")
                assertEquals(1, sql.executeUpdate("DELETE FROM databasechangelog WHERE id = 'link-existing-track-artists'"))
            }
        }
        RuntimeLiquibaseMigrator.update(runtime.runtime.configuration, source)
        assertEquals(ownerId, indexed(track).albumArtistId)
        assertNotEquals(ownerId, indexed(other).albumArtistId)
        val guestId = indexed(track).artistIds.last()
        val otherId = indexed(other).artistIds.last()
        assertNotEquals(guestId, otherId)
        assertEquals(listOf("Lead", "Guest; A"), indexed(track).artists)
        assertEquals("Guest; A", catalog.artist(guestId)?.name)
        assertEquals(0L, catalog.artist(guestId)?.albumCount)
        assertEquals(0L, catalog.artist(ownerId)?.trackCount)

        LeafAccountRepositoryFixture().use { accounts ->
            val user = accounts.owner
            accounts.source.connection.use { connection ->
                connection.createStatement().use { sql ->
                    for (name in listOf("Guest; A", "Missing")) {
                        sql.executeUpdate("INSERT INTO legacy_favorite_artist (user_id, library_id, artist_name, created_at) " +
                            "VALUES ($user, ${first.id}, '$name', TIMESTAMP '2024-01-02 00:00:00')")
                    }
                }
            }
            val migration = CatalogPreferenceMigration(source, accounts.source)
            repeat(2) { migration.migrate() }
            val dao = FavoriteDao(accounts.source)
            val favorites = FavoriteService(dao, catalog)
            assertEquals(listOf(guestId), dao.artistIds(user))
            assertEquals(guestId, favorites.artists(user).single().id)
            assertTrue(favorites.artists(user, setOf(second.id!!.toLong())).isEmpty())
            assertFalse(favorites.setArtist(user, otherId, true, setOf(first.id!!.toLong())))
            accounts.source.connection.use { connection ->
                connection.createStatement().use { sql ->
                    sql.executeQuery("SELECT artist_name FROM legacy_favorite_artist WHERE unresolved").use { rows ->
                        assertEquals(listOf("Missing"), buildList { while (rows.next()) add(rows.getString(1)) })
                    }
                    sql.executeQuery("SELECT created_at FROM favorite_artist").use { rows ->
                        assertTrue(rows.next())
                        assertEquals("2024-01-02", rows.getDate(1).toString())
                    }
                }
            }
        }
    }

    @Test
    fun retaggingReplacesRolesAndKeepsPerformerOrderWithoutDuplicates() = fixture().use { runtime ->
        val catalog = MediaCatalogService(CatalogQueries(runtime.coreDataSource, runtime.coreDataSource))
        val dao = runtime.runtime.createPersistenceGraph().daos.mediaFileDao
        val folders = runtime.mediaFolderService.getAllMusicFolders(true, true)
        val track = runtime.add(folders.single())
        assertEquals(track.id, dao.getSongByArtistAndTitle("Guest; A", "Track", folders)?.id)
        assertEquals(track.id, dao.getSongsByArtist("Guest; A", 0, 5, folders).single().id)
        assertTrue(dao.getSongsByArtist("Owner", 0, 5, folders).isEmpty())
        fun indexed() = requireNotNull(catalog.track(track.id!!.toLong()))
        val original = indexed()
        val guest = original.artistIds.last()
        track.artists = listOf("Guest; A", "Lead", " Guest; A ")
        track.albumArtist = "Guest; A"
        dao.createOrUpdateMediaFile(track) {}
        assertEquals(original.artistIds.reversed(), indexed().artistIds)
        assertEquals(guest, indexed().albumArtistId)
        assertEquals(1L, catalog.artist(guest)?.trackCount)
        assertEquals(1L, catalog.artist(guest)?.albumCount)
        assertNull(catalog.artist(original.albumArtistId!!))
        track.artists = emptyList()
        track.albumArtist = null
        dao.createOrUpdateMediaFile(track) {}
        assertEquals(listOf(original.artistIds.first()), indexed().artistIds)
        assertEquals(original.artistIds.first(), indexed().albumArtistId)
        assertNull(catalog.artist(guest))
        track.mediaType = MediaFile.MediaType.VIDEO
        dao.createOrUpdateMediaFile(track) {}
        assertTrue(catalog.artistPage(null, 10, 0).first.isEmpty())
    }

    private fun fixture() = ApiRuntimeFixture(home.resolve("runtime"), Files.createDirectory(home.resolve("music")), "artists_${home.fileName}")

    private fun ApiRuntimeFixture.add(folder: MusicFolder): MediaFile {
        val file = MediaFile().apply {
            path = "song.flac"
            folderId = folder.id
            mediaType = MediaFile.MediaType.MUSIC
            title = "Track"
            artist = "Lead"
            artists = listOf("Lead", "Guest; A")
            albumArtist = "Owner"
            albumName = "Compilation"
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
