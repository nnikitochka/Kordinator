package su.nnedition.kord.ktor

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.sql.SQLException
import java.util.zip.ZipInputStream
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.dao.playlist.UserPlaylistDao
import su.nnedition.kord.dao.playback.SavedPlayQueueDao
import su.nnedition.kord.dao.user.FavoriteDao
import su.nnedition.kord.dao.user.UserRatingDao
import su.nnedition.kord.dao.catalog.CatalogQueries
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import su.nnedition.kord.dao.DatabaseDao
import su.nnedition.kord.dao.JdbcHelper
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.DatabaseService
import su.nnedition.kord.service.FavoriteService
import su.nnedition.kord.service.MediaCatalogService
import su.nnedition.kord.service.SavedPlayQueueService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.TaskSchedulingService
import su.nnedition.kord.service.UserPlaylistService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DatabaseArchiveApiTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun currentArchiveRestoresAccountsAndCatalogAndOldArchiveDoesNotReplaceAccounts() {
        val sourceMusic = Files.createDirectory(home.resolve("source-music"))
        val targetMusic = Files.createDirectory(home.resolve("target-music"))
        ApiRuntimeFixture(home.resolve("source"), sourceMusic, "export_${home.fileName}").use { source ->
            ApiRuntimeFixture(home.resolve("target"), targetMusic, "restore_${home.fileName}").use { target ->
                KordinatorDatabase.migrate(source.coreDataSource)
                KordinatorDatabase.migrate(target.coreDataSource)

                val sourceAuth = LocalAuthService(LocalAuthDao(source.coreDataSource))
                sourceAuth.createInitialAdmin("export-admin", ADMIN_PASSWORD)
                val listener = sourceAuth.createUser("listener", LISTENER_PASSWORD, email = "listener@example.com")
                val library = source.mediaFolderService.getAllMusicFolders(true, true, true).single()
                val libraryId = requireNotNull(library.id).toLong()
                assertTrue(sourceAuth.setAllowedLibraries(listener, setOf(libraryId)))
                mockCoreCatalog(source, library, "song.mp3", "NULL", 1, artist = "Автор", album = "Альбом")
                val sourceCatalog = MediaCatalogService(CatalogQueries(source.coreDataSource, source.coreDataSource))
                val trackId = sourceCatalog.tracks(libraryId = libraryId, query = null, limit = 10, offset = 0).single().id
                val artistId = assertNotNull(sourceCatalog.track(trackId)).artistIds.single()
                assertTrue(FavoriteService(FavoriteDao(source.coreDataSource), sourceCatalog).setArtist(listener, artistId, true))
                val playlist = UserPlaylistService(UserPlaylistDao(source.coreDataSource), sourceCatalog)
                    .create(listener, "Плейлист", listOf(trackId, trackId))
                assertTrue(FavoriteService(FavoriteDao(source.coreDataSource), sourceCatalog).set(listener, trackId, true))
                SavedPlayQueueService(SavedPlayQueueDao(source.coreDataSource), sourceCatalog)
                    .save(listener, listOf(trackId, trackId), trackId, 1200)
                UserRatingDao(source.coreDataSource).save(listener, trackId, 5)
                val adminToken = assertNotNull(sourceAuth.login("export-admin", ADMIN_PASSWORD)).token
                val listenerToken = assertNotNull(sourceAuth.login("listener", LISTENER_PASSWORD)).token
                assertNotNull(sourceAuth.createPasswordRecovery("listener@example.com"))

                val archive = singleSlotPool(source).use { pool ->
                    val database = DatabaseService(
                        mock(SettingsService::class.java), DatabaseDao(JdbcHelper(pool), pool),
                        mock(TaskSchedulingService::class.java), source.runtime.configuration,
                    )
                    export(sourceAuth, database, adminToken)
                }
                val entries = readEntries(archive)
                assertEquals(11, entries.size)
                val accounts = entries.getValue(ACCOUNTS_FILE)
                assertFalse(accounts.contains("USER_SESSION", ignoreCase = true))
                assertFalse(accounts.contains("PASSWORD_RECOVERY_TOKEN", ignoreCase = true))
                assertFalse(accounts.contains(listenerToken))

                val targetAuth = LocalAuthService(LocalAuthDao(target.coreDataSource))
                targetAuth.createInitialAdmin("target-admin", ADMIN_PASSWORD)
                val targetToken = assertNotNull(targetAuth.login("target-admin", ADMIN_PASSWORD)).token
                val db = databaseService(target)
                verifyFailedRestore(db, targetAuth, targetToken, entries)
                val obsolete = Files.createDirectory(home.resolve("retired-only"))
                Files.writeString(obsolete.resolve("8.xml"), """
                    <databaseChangeLog xmlns="http://www.liquibase.org/xml/ns/dbchangelog"
                        xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                        xsi:schemaLocation="http://www.liquibase.org/xml/ns/dbchangelog http://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-latest.xsd">
                        <changeSet id="old" author="kordinator-data">
                            <insert tableName="sonoslink"><column name="linkcode" value="old"/></insert>
                        </changeSet>
                    </databaseChangeLog>
                """.trimIndent())
                assertFailsWith<IllegalArgumentException> { db.importDB(obsolete) }
                assertNotNull(targetAuth.authenticate(targetToken))
                val incomplete = Files.createDirectory(home.resolve("incomplete-upload"))
                entries.filterKeys { it != ACCOUNTS_FILE }.forEach { (name, value) ->
                    Files.writeString(incomplete.resolve(name), value)
                }
                assertFailsWith<IllegalArgumentException> { db.importDB(incomplete) }
                assertNotNull(targetAuth.authenticate(targetToken))

                testApplication {
                    application {
                        val api = ApiContext(
                            accounts = AccountServices(auth = targetAuth),
                            admin = AdminServices(database = db),
                        )
                        configureApiRouting(api)
                    }
                    val imported = client.post("/api/v1/admin/database/import") {
                        bearerAuth(targetToken)
                        setBody(MultiPartFormDataContent(formData {
                            append("file", archive, Headers.build {
                                append(HttpHeaders.ContentDisposition, "form-data; name=\"file\"; filename=\"export.zip\"")
                            })
                        }))
                    }
                    assertEquals(HttpStatusCode.Accepted, imported.status, imported.bodyAsText())
                    assertTrue(imported.bodyAsText().contains("Import complete"))
                }
                assertNull(targetAuth.authenticate(targetToken))
                assertNull(targetAuth.authenticate(listenerToken))
                target.coreDataSource.connection.use { connection ->
                    connection.createStatement().use { statement ->
                        statement.executeQuery("select count(*) from password_recovery_token").use { rows ->
                            assertTrue(rows.next())
                            assertEquals(0, rows.getInt(1))
                        }
                    }
                }
                assertNotNull(targetAuth.login("export-admin", ADMIN_PASSWORD))
                val restored = assertNotNull(targetAuth.login("listener", LISTENER_PASSWORD))
                assertEquals(listener, assertNotNull(targetAuth.authenticate(restored.token)).id)
                assertEquals(setOf(libraryId), targetAuth.allowedLibraries(listener))

                val targetCatalog = MediaCatalogService(CatalogQueries(target.coreDataSource, target.coreDataSource))
                assertEquals("NULL", targetCatalog.track(trackId)?.title)
                assertEquals(listOf(artistId), targetCatalog.track(trackId)?.artistIds)
                assertEquals(5, UserRatingDao(target.coreDataSource).get(listener, trackId))
                val restoredFavorites = FavoriteService(FavoriteDao(target.coreDataSource), targetCatalog)
                assertEquals(artistId, restoredFavorites.artists(listener).single().id)
                val targetPlaylists = UserPlaylistService(UserPlaylistDao(target.coreDataSource), targetCatalog)
                assertEquals("Плейлист", targetPlaylists.get(listener, playlist.id)?.name)
                assertEquals(listOf(trackId, trackId), targetPlaylists.runtimeTrackIds(playlist.id))
                assertEquals(listOf(trackId), FavoriteService(FavoriteDao(target.coreDataSource), targetCatalog).list(listener, 10, 0).map { it.id })
                val queue = SavedPlayQueueService(SavedPlayQueueDao(target.coreDataSource), targetCatalog).get(listener)
                assertEquals(listOf(trackId, trackId), queue.trackIds)
                assertEquals(trackId, queue.currentTrackId)
                assertEquals(1200L, queue.positionMillis)
                assertTrue(targetAuth.createUser("new-user", LISTENER_PASSWORD) > listener)

                val oldArchive = Files.createDirectory(home.resolve("legacy-upload"))
                entries.filterKeys { it != ACCOUNTS_FILE }.forEach { (name, value) ->
                    Files.writeString(oldArchive.resolve(if (name == CATALOG_FILE) "0.xml" else name), value)
                }
                val legacyRows = """
                    <changeSet id="removed-data" author="kordinator-data">
                        <insert tableName="STARRED_MEDIA_FILE"><column name="id" valueNumeric="77"/></insert>
                        <insert tableName="starred_album"><column name="id" valueNumeric="77"/></insert>
                        <insert tableName="starred_artist"><column name="id" valueNumeric="77"/></insert>
                        <insert tableName="user_rating"><column name="rating" valueNumeric="1"/></insert>
                        <insert tableName="USERS"><column name="username" value="listener"/></insert>
                        <insert tableName="music_folder_user"><column name="username" value="listener"/></insert>
                        <insert tableName="custom_avatar"><column name="username" value="listener"/></insert>
                        <insert tableName="player"><column name="id" valueNumeric="77"/></insert>
                        <insert tableName="player_transcoding"><column name="player_id" valueNumeric="77"/></insert>
                        <insert tableName="PLAYLIST"><column name="id" valueNumeric="77"/></insert>
                        <insert tableName="user_credentials"><column name="username" value="old"/></insert>
                    </changeSet>
                """.trimIndent()
                val part = oldArchive.resolve("3.xml")
                val original = Files.readString(part)
                assertTrue(original.contains("</databaseChangeLog>"))
                Files.writeString(part, original.replace("</databaseChangeLog>", "$legacyRows</databaseChangeLog>"))
                db.importDB(oldArchive)
                assertEquals("Import complete", db.importStatus.message)
                assertEquals(5, UserRatingDao(target.coreDataSource).get(listener, trackId))
                assertNotNull(targetAuth.authenticate(restored.token))
                assertEquals(setOf(libraryId), targetAuth.allowedLibraries(listener))
                assertEquals(listOf(trackId, trackId), targetPlaylists.runtimeTrackIds(playlist.id))
                assertEquals(queue, SavedPlayQueueService(SavedPlayQueueDao(target.coreDataSource), targetCatalog).get(listener))
            }
        }
    }

    private fun verifyFailedRestore(
        database: DatabaseService,
        targetAuth: LocalAuthService,
        targetToken: String,
        entries: Map<String, String>,
    ) {
        val broken = Files.createDirectory(home.resolve("broken-upload"))
        entries.forEach { (name, value) -> Files.writeString(broken.resolve(name), value) }
        val invalidRow = """
            <changeSet id="bad-queue-entry" author="test">
                <insert tableName="user_play_queue_track">
                    <column name="user_id" valueNumeric="999999"/>
                    <column name="position" valueNumeric="0"/>
                    <column name="track_id" valueNumeric="1"/>
                </insert>
            </changeSet>
        """.trimIndent()
        Files.writeString(broken.resolve(ACCOUNTS_FILE), entries.getValue(ACCOUNTS_FILE)
            .replace("</databaseChangeLog>", "$invalidRow\n</databaseChangeLog>"))
        val exception = assertFailsWith<SQLException> { database.importDB(broken) }
        assertTrue(exception.sqlState.startsWith("23"), "${exception.sqlState}: ${exception.message}")
        assertTrue(database.importStatus.failed)
        assertTrue(Files.exists(broken))
        assertEquals("target-admin", assertNotNull(targetAuth.authenticate(targetToken)).username)
    }

    private fun export(auth: LocalAuthService, database: DatabaseService, adminToken: String): ByteArray {
        var result = ByteArray(0)
        testApplication {
            application {
                val api = ApiContext(
                    accounts = AccountServices(auth = auth),
                    admin = AdminServices(database = database),
                )
                configureApiRouting(api)
            }
            val exported = client.post("/api/v1/admin/database/export") { bearerAuth(adminToken) }
            assertEquals(HttpStatusCode.OK, exported.status, if (exported.status != HttpStatusCode.OK) exported.bodyAsText() else null)
            assertEquals("no-store", exported.headers[HttpHeaders.CacheControl])
            assertEquals("catalog-and-accounts", exported.headers["X-Kordinator-Database-Scope"])
            result = exported.bodyAsBytes()
        }
        return result
    }

    private fun readEntries(archive: ByteArray): Map<String, String> =
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            buildMap {
                while (true) {
                    val entry = zip.nextEntry ?: break
                    put(entry.name, zip.readBytes().toString(Charsets.UTF_8))
                }
            }
        }

    private fun singleSlotPool(runtime: ApiRuntimeFixture): HikariDataSource =
        HikariDataSource(HikariConfig().apply {
            jdbcUrl = runtime.coreDataSource.connection.use { it.metaData.url }
            username = "sa"
            password = ""
            maximumPoolSize = 1
            connectionTimeout = 1_000
        })

    private fun databaseService(runtime: ApiRuntimeFixture) = DatabaseService(
        mock(SettingsService::class.java),
        runtime.runtime.createPersistenceGraph().daos.databaseDao.withAccounts(runtime.coreDataSource),
        mock(TaskSchedulingService::class.java), runtime.runtime.configuration,
    )

    private companion object {
        const val ACCOUNTS_FILE = "kordinator-accounts-v2.xml"
        const val CATALOG_FILE = "kordinator-catalog-v2.xml"
        const val ADMIN_PASSWORD = "Strong admin password for a test"
        const val LISTENER_PASSWORD = "Strong listener password for a test"
    }
}
