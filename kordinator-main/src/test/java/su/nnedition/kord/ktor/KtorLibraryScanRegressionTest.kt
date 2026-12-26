package su.nnedition.kord.ktor

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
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
import kotlinx.coroutines.delay
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.dao.library.LibraryScanDao
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.LibraryServices
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.library.scan.LibraryScanService
import su.nnedition.kord.service.media.MediaScannerService
import su.nnedition.kord.service.search.IndexManager
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KtorLibraryScanRegressionTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun scheduledFailureFailsWaitingJobAndProtectsTheActiveLibraryPath() {
        val music = Files.createDirectory(home.resolve("music"))
        val replacement = Files.createDirectory(home.resolve("replacement"))
        KtorRuntimeFixture(home.resolve("runtime"), music, "scan_failure_${home.fileName}").useWithSettingsHome { fixture ->
            val runtime = fixture.runtime
            val dataSource = fixture.coreDataSource
            KordinatorDatabase.migrate(dataSource)
            val daos = runtime.createPersistenceGraph().daos
            val settings = runtime.createSettingsService().apply { setIndexCreationInterval(-1) }
            val real = createRealMediaServices(fixture)
            val index = Mockito.mock(IndexManager::class.java)
            val started = CountDownLatch(1)
            val release = CountDownLatch(1)
            Mockito.doAnswer {
                started.countDown()
                check(release.await(10, TimeUnit.SECONDS))
                error("Test indexing failure")
            }.`when`(index).startIndexing(true)
            val scanner = MediaScannerService(
                settings, index, real.mediaFileService, fixture.mediaFolderService,
                runtime.createCoverArtService(daos.coverArtDao), daos.mediaFileDao, daos.artistDao, daos.albumDao,
                runtime.createTaskSchedulingService(), 1,
            )
            val scans = LibraryScanService(LibraryScanDao(dataSource), fixture.mediaFolderService, real.mediaFileService, scanner)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "an administrator password")
            val token = auth.login("admin", "an administrator password")!!.token
            val folder = fixture.mediaFolderService.getAllMusicFolders().single()
            val id = folder.id!!
            val second = MusicFolder(
                Files.createDirectory(home.resolve("other")), "Other", MusicFolder.Type.MEDIA, true, Instant.now(),
            )
            fixture.mediaFolderService.createMusicFolder(second)
            val secondId = second.id!!
            val mapper = jacksonObjectMapper()
            val automatic = scanner.startOrJoinScan(automatic = true)
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS))
                testApplication {
                    application {
                        val api = ApiContext(
                            accounts = AccountServices(auth = auth),
                            library = LibraryServices(folders = fixture.mediaFolderService, scans = scans),
                        )
                        configureApiRouting(api)
                    }
                    val rejected = client.put("/api/v1/admin/libraries/$id") {
                        bearerAuth(token)
                        contentType(ContentType.Application.Json)
                        setBody(mapper.writeValueAsString(mapOf("name" to "Moved", "path" to replacement.toString())))
                    }
                    assertEquals(HttpStatusCode.Conflict, rejected.status)
                    assertEquals("scan_in_progress", mapper.readTree(rejected.bodyAsText())["code"].asText())
                    assertEquals(music, fixture.mediaFolderService.getMusicFolderById(id)?.path)

                    for (libraryId in listOf(id, secondId)) {
                        assertEquals(HttpStatusCode.Accepted, client.post("/api/v1/admin/libraries/$libraryId/scan") {
                            bearerAuth(token)
                        }.status)
                    }
                    suspend fun status(libraryId: Int) = mapper.readTree(client.get("/api/v1/admin/libraries/$libraryId/scan") {
                        bearerAuth(token)
                    }.bodyAsText())
                    for (attempt in 0 until 100) {
                        if (status(id)["state"].asText() == "RUNNING" && status(secondId)["state"].asText() == "RUNNING") break
                        delay(20)
                    }
                    assertEquals("RUNNING", status(id)["state"].asText())
                    assertEquals("RUNNING", status(secondId)["state"].asText())
                    release.countDown()
                    for (libraryId in listOf(id, secondId)) {
                        for (attempt in 0 until 100) {
                            if (status(libraryId)["state"].asText() == "FAILED") break
                            delay(20)
                        }
                        val failed = status(libraryId)
                        assertEquals("FAILED", failed["state"].asText())
                        assertEquals(1, failed["errorCount"].asInt())
                        assertEquals(0, failed["tracksScanned"].asInt())
                    }
                    assertTrue(automatic.completion.isCompletedExceptionally)
                    assertEquals("QUEUED", scans.enqueue(id.toLong()).state)

                    second.setEnabled(false)
                    fixture.mediaFolderService.updateMusicFolder(second)
                    val moved = client.put("/api/v1/admin/libraries/$secondId") {
                        bearerAuth(token)
                        contentType(ContentType.Application.Json)
                        setBody(mapper.writeValueAsString(mapOf("name" to second.name, "path" to replacement.toString())))
                    }
                    assertEquals(HttpStatusCode.Accepted, moved.status, moved.bodyAsText())
                    val scanId = mapper.readTree(moved.bodyAsText())["scanId"].asText()
                    assertTrue(scanId.isNotBlank())
                    for (attempt in 0 until 100) {
                        val current = status(secondId)
                        if (current["id"].asText() == scanId && current["state"].asText() == "FAILED") break
                        delay(20)
                    }
                    val disabled = status(secondId)
                    assertEquals(scanId, disabled["id"].asText())
                    assertEquals("FAILED", disabled["state"].asText())
                }
            } finally {
                release.countDown()
                automatic.completion.handle { _, _ -> Unit }.get(5, TimeUnit.SECONDS)
            }
        }
    }
}
