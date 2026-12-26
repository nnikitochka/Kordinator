package su.nnedition.kord.ktor

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.audit.AuditEventRecorder
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.CallerContext
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.TagEditService
import su.nnedition.kord.service.TrackTagUpdate
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AuditServices
import su.nnedition.kord.api.services.LibraryServices
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class KtorTrackTagTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun malformedTagBodiesReturnInvalidRequest() {
        HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:ktor_track_tags_body_errors_${home.fileName}"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        }).use { dataSource ->
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            val adminToken = auth.login("admin", "a strong password for tests")!!.token
            val file = Mockito.mock(MediaFile::class.java)
            Mockito.`when`(file.isFile).thenReturn(true)
            val mediaFiles = Mockito.mock(MediaFileService::class.java)
            Mockito.`when`(mediaFiles.getMediaFile(42)).thenReturn(file)
            val folders = Mockito.mock(MediaFolderService::class.java)
            val tags = Mockito.mock(TagEditService::class.java)

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        library = LibraryServices(
                            folders = folders,
                            files = mediaFiles,
                            tags = tags,
                        ),
                    )
                    configureApiRouting(api)
                }
                assertInvalidTagRequestBodies(client, adminToken)
            }
        }
    }

    @Test
    fun tagEditingRequiresAdministratorAndUsesTheAuthenticatedCaller() {
        HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:ktor_track_tags_${home.fileName}"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        }).use { dataSource ->
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            auth.createInitialAdmin("admin", "a strong password for tests")
            auth.createUser("listener", "another strong password")
            val adminToken = auth.login("admin", "a strong password for tests")!!.token
            val listenerToken = auth.login("listener", "another strong password")!!.token

            val folders = Mockito.mock(MediaFolderService::class.java)
            val folder = Mockito.mock(MusicFolder::class.java)
            Mockito.`when`(folder.id).thenReturn(1)
            Mockito.`when`(folders.getAllMusicFolders(false, false)).thenReturn(listOf(folder))
            val file = Mockito.mock(MediaFile::class.java)
            Mockito.`when`(file.isFile).thenReturn(true)
            val mediaFiles = Mockito.mock(MediaFileService::class.java)
            Mockito.`when`(mediaFiles.getMediaFile(42)).thenReturn(file)
            var capturedData: TrackTagUpdate? = null
            var capturedCaller: CallerContext? = null
            var snapshotReads = 0
            val rawBeforeAfter = mutableListOf<AuditEvent>()
            val tags = object : TagEditService(
                Mockito.mock(su.nnedition.kord.service.metadata.MetaDataParserFactory::class.java),
                mediaFiles,
                folders,
            ) {
                override fun setTags(data: TrackTagUpdate, callerContext: CallerContext): String {
                    capturedData = data
                    capturedCaller = callerContext
                    return "UPDATED"
                }

                override fun readTagSnapshot(mediaFileId: Int): Map<String, Any?> {
                    snapshotReads++
                    return mapOf("artist" to if (snapshotReads == 1) "Raw artist before" else "Raw artist after")
                }
            }
            val recorder = AuditEventRecorder { event -> rawBeforeAfter += event }

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        library = LibraryServices(
                            folders = folders,
                            files = mediaFiles,
                            tags = tags,
                        ),
                        audit = AuditServices(recorder = recorder),
                    )
                    configureApiRouting(api)
                }

                assertEquals(403, client.put("/api/v1/tracks/42/tags") {
                    bearerAuth(listenerToken)
                    setBody("""{"title":"forbidden"}""")
                }.status.value)
                assertEquals(400, client.put("/api/v1/tracks/nope/tags") {
                    bearerAuth(adminToken)
                    setBody("{}")
                }.status.value)
                val updated = client.put("/api/v1/tracks/42/tags") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"artist":"Artist","album":"Album","title":"Title","genre":"Rock","track":2,"year":2024}""")
                }
                assertEquals(200, updated.status.value, updated.bodyAsText())
                assertEquals("UPDATED", jacksonObjectMapper().readTree(updated.bodyAsText()).get("result").asText())
                assertEquals("Title", capturedData?.title)
                assertEquals(2, capturedData?.track)
                assertEquals(true, capturedCaller?.isAuthenticated)
                assertEquals(true, capturedCaller?.hasFolderAccess(1))
                assertEquals(true, capturedData?.updateReleaseDate)
                assertEquals("2024", capturedData?.releaseDate)
                assertEquals("Raw artist before", rawBeforeAfter.single().details["artist.before"])
                assertEquals("Raw artist after", rawBeforeAfter.single().details["artist.after"])
                for ((body, expectedDate, changesDate) in listOf(
                    Triple("""{"title":"Only a title"}""", null, false),
                    Triple("""{"releaseDate":"2026.02.27"}""", "2026-02-27", true),
                    Triple("""{"releaseDate":null}""", null, true),
                    Triple("""{"year":null}""", null, true),
                )) {
                    val response = client.put("/api/v1/tracks/42/tags") {
                        bearerAuth(adminToken)
                        contentType(ContentType.Application.Json)
                        setBody(body)
                    }
                    assertEquals(200, response.status.value, response.bodyAsText())
                    assertEquals(expectedDate, capturedData?.releaseDate)
                    assertEquals(changesDate, capturedData?.updateReleaseDate)
                }
                for (body in listOf(
                    """{"releaseDate":"2026-02-30"}""", """{"releaseDate":"27.02.2026"}""",
                    """{"releaseDate":"2026.02-27"}""", """{"releaseDate":2026}""",
                    """{"releaseDate":"2026","year":2026}""", """{"year":2026.5}""",
                    """{"year":0}""",
                )) {
                    assertEquals(400, client.put("/api/v1/tracks/42/tags") {
                        bearerAuth(adminToken)
                        contentType(ContentType.Application.Json)
                        setBody(body)
                    }.status.value, body)
                }

            }
        }
    }

    private suspend fun assertInvalidTagRequestBodies(client: io.ktor.client.HttpClient, adminToken: String) {
        val requests = listOf(
            Triple("{", ContentType.Application.Json, "malformed JSON"),
            Triple("[]", ContentType.Application.Json, "non-object JSON"),
            Triple("not json", ContentType.Text.Plain, "unsupported content type"),
        )
        for ((requestBody, type, description) in requests) {
            val response = client.put("/api/v1/tracks/42/tags") {
                bearerAuth(adminToken)
                contentType(type)
                setBody(requestBody)
            }
            assertEquals(400, response.status.value, description)
            val body = response.bodyAsText()
            assertEquals(true, body.contains("\"code\":\"invalid_request\""), "$description: $body")
            assertEquals(true, body.contains("Expected a JSON object"), "$description: $body")
        }
        val unauthorized = client.put("/api/v1/tracks/42/tags") {
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(401, unauthorized.status.value)
    }
}
