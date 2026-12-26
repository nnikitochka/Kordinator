package su.nnedition.kord.ktor

import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.request
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.CatalogServices
import su.nnedition.kord.api.services.LibraryServices
import su.nnedition.kord.api.services.MonitoringServices
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.ArtworkSearchService
import su.nnedition.kord.service.MediaCatalogService
import su.nnedition.kord.service.StatusService
import su.nnedition.kord.service.TagEditService
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService

class AdministratorAccessTest {
    private val auth = mock(LocalAuthService::class.java).apply {
        doReturn(LocalUserPrincipal(1, "owner", "ADMIN")).`when`(this).authenticate("owner")
        doReturn(LocalUserPrincipal(2, "admin", "USER")).`when`(this).authenticate("listener")
        doReturn(LocalUserPrincipal(3, "guest", "USER", setOf(7L))).`when`(this).authenticate("guest")
    }
    private val catalog = mock(MediaCatalogService::class.java)
    private val api = ApiContext(
        accounts = AccountServices(auth = auth),
        catalog = CatalogServices(media = catalog, artworkSearch = mock(ArtworkSearchService::class.java)),
        monitoring = MonitoringServices(status = mock(StatusService::class.java)),
        library = LibraryServices(
            folders = mock(MediaFolderService::class.java),
            files = mock(MediaFileService::class.java),
            tags = mock(TagEditService::class.java),
        ),
    )

    @Test
    fun protectedOperationsRejectAnonymousAndNonAdminRequestsBeforeProcessingInput() = testApplication {
        application { configureApiRouting(api) }
        for ((verb, paths) in protectedOperations) {
            for (path in paths) {
                val url = "/api/v1/$path"
                val anonymous = client.request(url) { method = verb }
                assertEquals(HttpStatusCode.Unauthorized, anonymous.status, "$verb $path")
                val denied = client.request(url) {
                    method = verb
                    bearerAuth("listener")
                }
                assertEquals(HttpStatusCode.Forbidden, denied.status, "$verb $path")
                val message = if (path == "tracks/1/tags") {
                    "Only administrators can edit track tags"
                } else {
                    "Administrator role required"
                }
                assertEquals(ApiError("forbidden", message), Json.decodeFromString<ApiError>(denied.bodyAsText()), "$verb $path")
                if (path == "admin/health" || path.startsWith("admin/event-journal")) {
                    assertEquals("no-store", denied.headers[HttpHeaders.CacheControl], "$verb $path")
                }
            }
        }
    }

    @Test
    fun roleComesFromTheSessionAndUserRoutesRemainAccessible() = testApplication {
        application { configureApiRouting(api) }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/admin/users") { bearerAuth("invalid") }.status)
        assertEquals(HttpStatusCode.OK, client.get("/api/v1/admin/users") { bearerAuth("owner") }.status)
        for (path in listOf("now-playing", "artwork/search?artist=test", "genres")) {
            val response = client.get("/api/v1/$path") { bearerAuth("listener") }
            assertEquals(HttpStatusCode.OK, response.status, path)
        }
    }

    @Test
    fun onlyAdministratorsReceiveUnrestrictedCatalogAccess() = testApplication {
        application { configureApiRouting(api) }
        for (token in listOf("owner", "listener", "guest")) {
            assertEquals(HttpStatusCode.OK, client.get("/api/v1/genres") { bearerAuth(token) }.status)
        }
        verify(catalog).genres(null, ";")
        verify(catalog).genres(emptySet(), ";")
        verify(catalog).genres(setOf(7L), ";")
    }

    private val protectedOperations = mapOf(
        HttpMethod.Get to listOf(
            "admin/event-journal/settings", "admin/event-journal", "admin/settings/database", "admin/database/operations",
            "admin/libraries", "admin/libraries/1/scan", "admin/players", "admin/settings/general",
            "admin/settings/transcoding", "admin/settings/advanced", "admin/settings/music-folders", "admin/health",
            "admin/path-watchers", "admin/scheduled-tasks", "admin/cache-statistics", "admin/transfer-statistics",
            "admin/user-transfer-statistics", "admin/server-info", "admin/server-log", "admin/getting-started",
            "admin/users/1/libraries", "admin/users", "admin/users/1", "admin/metadata-issues",
        ),
        HttpMethod.Put to listOf(
            "admin/event-journal/settings", "admin/settings/database", "admin/libraries/1", "admin/players/1",
            "admin/settings/general", "admin/settings/transcoding", "admin/settings/advanced", "admin/settings/music-folders",
            "admin/users/1/libraries", "admin/users/1", "admin/users/1/role", "admin/users/1/enabled",
            "admin/users/1/password", "admin/users/1/email", "library/directories/1/artwork/from-search",
            "tracks/1/artwork/embed", "library/directories/1/artwork", "tracks/1/tags",
        ),
        HttpMethod.Post to listOf(
            "admin/event-journal/archive", "admin/database/backup", "admin/database/export", "admin/database/import",
            "admin/libraries", "admin/libraries/1/files", "admin/libraries/1/scan", "admin/players/1/clone",
            "admin/settings/music-folders/expunge", "admin/users",
        ),
        HttpMethod.Delete to listOf(
            "admin/libraries/1", "admin/players/1", "admin/cache-statistics/sample", "admin/getting-started", "admin/users/1",
        ),
    )
}
