package su.nnedition.kord.ktor

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import kotlinx.coroutines.delay
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.dao.library.LibraryScanDao
import su.nnedition.kord.api.module.admin.settings.UpdateMusicFolderEntry
import su.nnedition.kord.api.module.admin.settings.UpdateMusicFolderSettingsRequest
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.service.library.scan.LibraryScanService
import su.nnedition.kord.service.media.MediaLibraryScanRun
import su.nnedition.kord.service.media.MediaScannerService
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import su.nnedition.kord.command.MusicFolderSettingsCommand
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.MusicFolderAdministrationService
import org.mockito.Mockito
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import su.nnedition.kord.api.services.LibraryServices
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KtorMusicFolderSettingsTest {
    @Test
    fun librarySettingsAreAdminOnlyAndSupportSnapshotUpdateAndExpunge() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_music_folder_settings"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })
        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            auth.createUser("listener", "listener password for tests")
            val adminToken = auth.login("admin", "a strong password for tests")!!.token
            val listenerToken = auth.login("listener", "listener password for tests")!!.token
            val settings = MusicFolderSettingsCommand().apply {
                interval = "24"
                hour = "3"
                uploadsFolder = "Uploads"
                excludePatternString = ""
                musicFolders = emptyList()
                deletedMusicFolders = emptyList()
            }
            val service = Mockito.mock(MusicFolderAdministrationService::class.java)
            Mockito.`when`(service.settings).thenReturn(settings)

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        admin = AdminServices(musicFolders = service),
                    )
                    configureApiRouting(api)
                }

                assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/admin/settings/music-folders") { bearerAuth(listenerToken) }.status)
                val read = client.get("/api/v1/admin/settings/music-folders") { bearerAuth(adminToken) }
                assertEquals(HttpStatusCode.OK, read.status)
                assertTrue(read.bodyAsText().contains("\"interval\":24"))

                val saved = client.put("/api/v1/admin/settings/music-folders") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{
                        "interval":48,"hour":4,"fastCache":true,"organizeByFolderStructure":false,
                        "uploadsFolder":"Uploads","excludePattern":".*\\.tmp$","ignoreSymbolicLinks":true,
                        "fullScan":false,"clearFullScanAfterScan":false,"folders":[]
                    }""")
                }
                assertEquals(HttpStatusCode.NoContent, saved.status, saved.bodyAsText())
                assertTrue(Mockito.mockingDetails(service).invocations.any { it.method.name == "save" })

                assertEquals(HttpStatusCode.Forbidden, client.post("/api/v1/admin/settings/music-folders/expunge") { bearerAuth(listenerToken) }.status)
                assertEquals(HttpStatusCode.NoContent, client.post("/api/v1/admin/settings/music-folders/expunge") { bearerAuth(adminToken) }.status)
                Mockito.verify(service).expunge()
            }
        }
    }

    @Test
    fun snapshotUsesSharedPathScanAndGrantCleanup(@TempDir home: Path) {
        val current = Files.createDirectory(home.resolve("music"))
        val oldSecond = Files.createDirectory(home.resolve("second"))
        val replacement = Files.createDirectory(home.resolve("replacement"))
        KtorRuntimeFixture(home.resolve("runtime"), current, "folder_operations_${home.fileName}").useWithSettingsHome { fixture ->
            val runtime = fixture.runtime
            val dataSource = fixture.coreDataSource
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "an administrator password")
            val userId = auth.createUser("listener", "a listener password")
            val token = auth.login("admin", "an administrator password")!!.token
            val folders = fixture.mediaFolderService
            val first = folders.getAllMusicFolders().single()
            val second = MusicFolder(oldSecond, "Second", MusicFolder.Type.MEDIA, true, Instant.now())
            folders.createMusicFolder(second)
            val firstId = first.id!!
            val secondId = second.id!!
            assertTrue(auth.setAllowedLibraries(userId, setOf(firstId.toLong(), secondId.toLong())))
            val settings = runtime.createSettingsService().apply { setIndexCreationInterval(-1) }
            val real = createRealMediaServices(fixture)
            val scanner = Mockito.mock(MediaScannerService::class.java)
            Mockito.`when`(scanner.startOrJoinScan(automatic = false)).thenAnswer {
                MediaLibraryScanRun(folders.getAllMusicFolders()).apply { completion.complete(Unit) }
            }
            val daos = runtime.createPersistenceGraph().daos
            val administration = runtime.createMusicFolderAdministrationService(
                settings, scanner, folders, daos.artistDao, daos.albumDao, daos.mediaFileDao,
                runtime.createIndexManager(), runtime.createCoverArtService(daos.coverArtDao),
            )
            val scans = LibraryScanService(LibraryScanDao(dataSource), folders, real.mediaFileService, scanner)
            val mapper = jacksonObjectMapper()
            fun snapshot(firstEntry: UpdateMusicFolderEntry, secondEntry: UpdateMusicFolderEntry) =
                UpdateMusicFolderSettingsRequest(
                    -1, 3, false, false, "Uploads", "", true, false, false, listOf(firstEntry, secondEntry),
                )
            val pending = scans.enqueue(secondId.toLong())

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        library = LibraryServices(folders = folders, scans = scans),
                        admin = AdminServices(musicFolders = administration),
                    )
                    configureApiRouting(api)
                }
                val rejected = client.put("/api/v1/admin/settings/music-folders") {
                    bearerAuth(token)
                    contentType(ContentType.Application.Json)
                    setBody(mapper.writeValueAsString(snapshot(
                        UpdateMusicFolderEntry(firstId, "Renamed", current.toString()),
                        UpdateMusicFolderEntry(secondId, second.name, replacement.toString()),
                    )))
                }
                assertEquals(HttpStatusCode.BadRequest, rejected.status)
                assertEquals(first.name, folders.getMusicFolderById(firstId)?.name)
                assertEquals(oldSecond, folders.getMusicFolderById(secondId)?.path)
                scans.run(pending.id)

                val updated = client.put("/api/v1/admin/settings/music-folders") {
                    bearerAuth(token)
                    contentType(ContentType.Application.Json)
                    setBody(mapper.writeValueAsString(snapshot(
                        UpdateMusicFolderEntry(firstId, "Moved", replacement.toString()),
                        UpdateMusicFolderEntry(secondId, second.name, oldSecond.toString(), delete = true),
                    )))
                }
                assertEquals(HttpStatusCode.NoContent, updated.status, updated.bodyAsText())
                assertEquals(replacement, folders.getMusicFolderById(firstId)?.path)
                assertEquals(null, folders.getMusicFolderById(secondId, true, true))
                assertEquals(setOf(firstId.toLong()), auth.allowedLibraries(userId))
                for (attempt in 0 until 100) {
                    if (scans.latestScan(firstId.toLong())?.state == "COMPLETED") break
                    delay(20)
                }
                assertEquals("COMPLETED", scans.latestScan(firstId.toLong())?.state)
            }
        }
    }
}
