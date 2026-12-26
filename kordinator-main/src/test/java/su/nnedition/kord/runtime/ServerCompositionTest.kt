package su.nnedition.kord.runtime

import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.Properties
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.module.admin.settings.GeneralSettingsPayload
import su.nnedition.kord.api.module.catalog.GenreListResponse
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.serialization.KordinatorJson

class ServerCompositionTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun adminSetupDoesNotStartWebOrMediaServices() {
        val runtime = runtime()
        runtime.lifecycleRegistry.use { lifecycle ->
            val services = ServerComposition(runtime)
            assertTrue(services.auth.requiresInitialAdmin())
            assertEquals(
                setOf("database", "dataSource", "event-journal-archive"),
                lifecycle.getShutdownItems().map { it.name() }.toSet(),
            )
        }
    }

    @Test
    fun serverRoutesUseOneGraphAndTheSameAdministratorAccount() = withAdminApi { runtime, services, token ->
        val api = services.api
        assertSame(api, services.api)
        assertSame(services.auth, api.accounts.auth)
        assertSame(runtime.createMediaFolderService(), api.library.folders)
        assertSame(runtime.createTaskSchedulingService(), api.admin.scheduler)
        assertSame(api.audit.archives, api.audit.store)
        val paths = listOf(
            "albums", "playlists", "me/play-queue", "admin/libraries", "admin/health",
            "admin/scheduled-tasks", "admin/event-journal",
        )
        for (path in paths) {
            val response = client.get("/api/v1/$path") { bearerAuth(token) }
            assertEquals(HttpStatusCode.OK, response.status, path)
        }
    }

    @Test
    fun generalSettingsReachTheCatalogWithoutRestart() = withAdminApi { runtime, _, token ->
        val folders = runtime.createMediaFolderService()
        folders.createMusicFolder(
            MusicFolder(null, home.resolve("music"), "Music", MusicFolder.Type.MEDIA, true, Instant.now()),
        )
        val folder = folders.getAllMusicFolders(true, true).single()
        val track = MediaFile().apply {
            path = "song.flac"
            folderId = folder.id
            mediaType = MediaFile.MediaType.MUSIC
            title = "Track"
            genre = "Rock|Jazz"
            parentPath = ""
            created = Instant.now()
            changed = created
            lastScanned = created
            childrenLastUpdated = created
            present = true
        }
        runtime.createPersistenceGraph().daos.mediaFileDao.createOrUpdateMediaFile(track) {}
        val path = "/api/v1/admin/settings/general"
        suspend fun settings() = KordinatorJson.api.decodeFromString<GeneralSettingsPayload>(
            client.get(path) { bearerAuth(token) }.bodyAsText(),
        )
        suspend fun genres() = KordinatorJson.api.decodeFromString<GenreListResponse>(
            client.get("/api/v1/genres") { bearerAuth(token) }.bodyAsText(),
        ).items.map { it.name }.toSet()

        assertEquals(setOf("Rock|Jazz"), genres())
        val update = settings().copy(
            genreSeparators = "|", musicFileTypes = "flac opus", welcomeTitle = "Новое",
            welcomeSubtitle = "Hi", welcomeMessage = "Music", loginMessage = "Login",
        )
        val response = client.put(path) {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(KordinatorJson.api.encodeToString(update))
        }
        assertEquals(HttpStatusCode.NoContent, response.status, response.bodyAsText())
        assertEquals(update.welcomeTitle, settings().welcomeTitle)
        assertEquals(setOf("flac", "opus"), runtime.createSettingsService().getMusicFileTypesSet())
        assertEquals(setOf("Rock|Jazz", "Rock", "Jazz"), genres())
    }

    private fun withAdminApi(
        block: suspend ApplicationTestBuilder.(RuntimeCompositionRoot, ServerComposition, String) -> Unit,
    ) {
        Files.createDirectories(home.resolve("music"))
        Files.writeString(home.resolve("kordinator.properties"), "GenreSeparators=;\nWelcomeTitle=Before\n")
        val runtime = runtime()
        runtime.lifecycleRegistry.use {
            val services = ServerComposition(runtime)
            val password = "temporary account password"
            services.auth.createInitialAdmin("owner", password)
            val token = requireNotNull(services.auth.login("owner", password)).token
            val api = services.api
            testApplication {
                application { configureApiRouting(api) }
                block(runtime, services, token)
            }
        }
    }

    private fun runtime(): RuntimeCompositionRoot {
        val configuration = RuntimeConfigurationLoader().load(
            arrayOf(
                "--kordinator.home=$home",
                "--kordinator.database.migrations.parameters.defaultMusicFolder=${home.resolve("music")}",
                "--IndexCreationInterval=-1",
            ),
            Properties(), emptyMap(), Properties(),
        )
        return RuntimeCompositionRoot(configuration)
    }
}
