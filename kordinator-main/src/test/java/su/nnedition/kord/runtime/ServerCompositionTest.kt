package su.nnedition.kord.runtime

import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import java.nio.file.Path
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.service.ConfigurationPropertiesService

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
    fun serverRoutesUseOneGraphAndTheSameAdministratorAccount() {
        val runtime = runtime()
        val previous = System.setProperty("kordinator.home", home.toString())
        try {
            ConfigurationPropertiesService.reset()
            runtime.lifecycleRegistry.use {
                val services = ServerComposition(runtime)
                val password = "temporary account password"
                services.auth.createInitialAdmin("owner", password)
                val token = requireNotNull(services.auth.login("owner", password)).token
                val api = services.api
                assertSame(api, services.api)
                assertSame(services.auth, api.accounts.auth)
                assertSame(runtime.createMediaFolderService(), api.library.folders)
                assertSame(runtime.createTaskSchedulingService(), api.admin.scheduler)
                assertSame(api.audit.archives, api.audit.store)
                testApplication {
                    application { configureApiRouting(api) }
                    val paths = listOf(
                        "albums", "playlists", "me/play-queue", "admin/libraries", "admin/health",
                        "admin/scheduled-tasks", "admin/event-journal",
                    )
                    for (path in paths) {
                        val response = client.get("/api/v1/$path") { bearerAuth(token) }
                        assertEquals(HttpStatusCode.OK, response.status, path)
                    }
                }
            }
        } finally {
            if (previous == null) System.clearProperty("kordinator.home") else System.setProperty("kordinator.home", previous)
        }
    }

    private fun runtime(): RuntimeCompositionRoot {
        val configuration = RuntimeConfigurationLoader().load(
            arrayOf(
                "--kordinator.home=$home",
                "--kordinator.database.migrations.parameters.defaultMusicFolder=${home.resolve("music")}",
                "--IndexCreationInterval=-1",
            ),
            null, emptyMap(), Properties(), emptyMap(),
        )
        return RuntimeCompositionRoot(configuration)
    }
}
