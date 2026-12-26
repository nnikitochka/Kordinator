package su.nnedition.kord.ktor

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.ArtworkSearchResult
import su.nnedition.kord.service.ArtworkManagementService
import su.nnedition.kord.service.ArtworkSearchService
import su.nnedition.kord.service.StoredArtwork
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.CatalogServices
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KtorArtworkTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun selectedArtworkJsonBodyErrorsReturnInvalidRequest() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:artwork_body_errors_${home.fileName}"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })
        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            val adminToken = auth.login("admin", "a strong password for tests")!!.token
            val search = ArtworkSearchService(searchProvider = { emptyList() }, imageDownloader = { byteArrayOf() })
            val management = Mockito.mock(ArtworkManagementService::class.java)
            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        catalog = CatalogServices(artworkSearch = search, artworkManagement = management),
                    )
                    configureApiRouting(api)
                }
                assertArtworkSelectionBodyError(client, adminToken)
            }
        }
    }

    @Test
    fun artworkSearchAndDirectoryUpdateRequireBearerAndAdministratorAccess() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_artwork_api_${home.fileName}"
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
            val bytes = byteArrayOf(1, 2, 3, 4)
            val searchQueries = mutableListOf<String>()
            var savedDirectoryId: Int? = null
            var savedBytes: ByteArray? = null
            val management = object : ArtworkManagementService {
                override fun setDirectoryArtwork(directoryId: Int, bytes: ByteArray): StoredArtwork {
                    savedDirectoryId = directoryId
                    savedBytes = bytes
                    return StoredArtwork("Album/cover.png", "image/png", bytes.size)
                }
                override fun setTrackEmbeddedArtwork(trackId: Int, bytes: ByteArray) =
                    su.nnedition.kord.service.EmbeddedArtworkResult(trackId)
            }
            val search = ArtworkSearchService(
                searchProvider = { query ->
                    searchQueries += query
                    listOf(ArtworkSearchResult("https://lastfm.freetls.fastly.net/cover.png", "Artist", "Album"))
                },
                imageDownloader = { bytes },
            )

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        catalog = CatalogServices(artworkSearch = search, artworkManagement = management),
                    )
                    configureApiRouting(api)
                }

                assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/artwork/search?artist=Artist&album=Album").status)
                val matches = client.get("/api/v1/artwork/search?artist=Artist&album=Album") { bearerAuth(listenerToken) }
                assertEquals(HttpStatusCode.OK, matches.status)
                assertTrue(matches.bodyAsText().contains("https://lastfm.freetls.fastly.net/cover.png"))
                assertEquals(HttpStatusCode.OK, client.get("/api/v1/artwork/search?artist=Artist") {
                    bearerAuth(listenerToken)
                }.status)
                assertEquals(listOf("Artist Album", "Artist"), searchQueries)

                val denied = client.put("/api/v1/library/directories/12/artwork") {
                    bearerAuth(listenerToken)
                    setBody(bytes)
                }
                assertEquals(HttpStatusCode.Forbidden, denied.status)
                val unsupported = client.put("/api/v1/library/directories/12/artwork") {
                    bearerAuth(adminToken)
                    headers.append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody(bytes)
                }
                assertEquals(HttpStatusCode.UnsupportedMediaType, unsupported.status)

                val saved = client.put("/api/v1/library/directories/12/artwork") {
                    bearerAuth(adminToken)
                    headers.append(HttpHeaders.ContentType, ContentType.Image.PNG.toString())
                    setBody(bytes)
                }
                assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
                assertTrue(saved.bodyAsText().contains("Album/cover.png"))
                assertEquals(12, savedDirectoryId)
                assertTrue(savedBytes!!.contentEquals(bytes))

                val selected = client.put("/api/v1/library/directories/12/artwork/from-search") {
                    bearerAuth(adminToken)
                    headers.append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody("""{"artist":"Artist","album":"Album","imageUrl":"https://lastfm.freetls.fastly.net/cover.png"}""")
                }
                assertEquals(HttpStatusCode.OK, selected.status, selected.bodyAsText())
                assertTrue(selected.bodyAsText().contains("Album/cover.png"))
            }
        }
    }

    private suspend fun assertArtworkSelectionBodyError(client: io.ktor.client.HttpClient, adminToken: String) {
        val invalid = client.put("/api/v1/library/directories/12/artwork/from-search") {
            bearerAuth(adminToken)
            headers.append(HttpHeaders.ContentType, ContentType.Text.Plain.toString())
            setBody("not json")
        }
        assertEquals(HttpStatusCode.BadRequest, invalid.status)
        assertTrue(invalid.bodyAsText().contains("\"code\":\"invalid_request\""))
        assertTrue(invalid.bodyAsText().contains("Artwork selection is required"))
        val unauthorized = client.put("/api/v1/library/directories/12/artwork/from-search") {
            headers.append(HttpHeaders.ContentType, ContentType.Text.Plain.toString())
            setBody("not json")
        }
        assertEquals(HttpStatusCode.Unauthorized, unauthorized.status)
    }
}
