package su.nnedition.kord.ktor

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.DatabaseService
import su.nnedition.kord.service.SettingsService
import org.mockito.Mockito
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertContentEquals

class KtorDatabaseSettingsTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun databaseSettingsBodyContentTypeErrorsReturnInvalidRequest() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:database_settings_body_errors"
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
            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        admin = AdminServices(settings = Mockito.mock(SettingsService::class.java)),
                    )
                    configureApiRouting(api)
                }
                assertDatabaseSettingsBodyError(client, adminToken)
            }
        }
    }

    @Test
    fun databaseSettingsAreAdminOnlyAndKeepPasswordsOutOfResponses() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_database_settings"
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
            val settings = Mockito.mock(SettingsService::class.java)
            Mockito.`when`(settings.getDatabaseDriver()).thenReturn("org.hsqldb.jdbc.JDBCDriver")
            Mockito.`when`(settings.getDatabaseUrl()).thenReturn("jdbc:hsqldb:file:/srv/kordinator")
            Mockito.`when`(settings.getDatabaseUsername()).thenReturn("kordinator")
            Mockito.`when`(settings.getDatabasePassword()).thenReturn("stored-secret")
            Mockito.`when`(settings.getDatabaseMysqlVarcharMaxlength()).thenReturn(255)
            Mockito.`when`(settings.getDbBackupInterval()).thenReturn(-1)
            Mockito.`when`(settings.getDbBackupRetentionCount()).thenReturn(10)
            val database = Mockito.mock(DatabaseService::class.java)
            Mockito.`when`(database.backuppable()).thenReturn(true)
            Mockito.`when`(database.backupStatus).thenReturn(DatabaseService.OperationStatus(1, false, false, "Backup complete"))
            Mockito.`when`(database.importStatus).thenReturn(DatabaseService.OperationStatus(1, false, false, "Import complete"))

            Files.createDirectories(home)
            val exportFile = home.resolve("kordinator-export.zip")
            val exportBytes = "database-export".toByteArray()
            Files.write(exportFile, exportBytes)
            Mockito.`when`(database.exportDB()).thenReturn(exportFile)
            val previousHome = System.getProperty("kordinator.home")
            System.setProperty("kordinator.home", home.toString())
            try {
                testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        admin = AdminServices(settings = settings, database = database),
                    )
                    configureApiRouting(api)
                }

                assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/admin/settings/database") { bearerAuth(listenerToken) }.status)
                val read = client.get("/api/v1/admin/settings/database") { bearerAuth(adminToken) }
                assertEquals(HttpStatusCode.OK, read.status)
                assertTrue(read.bodyAsText().contains("\"passwordConfigured\":true"))
                assertFalse(read.bodyAsText().contains("stored-secret"))

                val updated = client.put("/api/v1/admin/settings/database") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{
                        "configType":"EXTERNAL","driver":"org.postgresql.Driver","url":"jdbc:postgresql://db/kordinator",
                        "username":"kordinator","password":"rotated-secret","backupIntervalHours":24,
                        "backupRetentionCount":7,"mysqlVarcharMaxlength":255
                    }""")
                }
                assertEquals(HttpStatusCode.OK, updated.status, updated.bodyAsText())
                assertTrue(updated.bodyAsText().contains("\"restartRequired\":true"))
                Mockito.verify(settings).save()
                assertEquals(HttpStatusCode.Forbidden, client.post("/api/v1/admin/database/backup") { bearerAuth(listenerToken) }.status)
                val backup = client.post("/api/v1/admin/database/backup") { bearerAuth(adminToken) }
                assertEquals(HttpStatusCode.OK, backup.status)
                assertTrue(backup.bodyAsText().contains("Backup complete"))
                Mockito.verify(database).backup()
                assertEquals(HttpStatusCode.Forbidden, client.post("/api/v1/admin/database/export") { bearerAuth(listenerToken) }.status)
                val exported = client.post("/api/v1/admin/database/export") { bearerAuth(adminToken) }
                assertEquals(HttpStatusCode.OK, exported.status)
                assertContentEquals(exportBytes, exported.bodyAsBytes())
                Mockito.verify(database).cleanup(exportFile)
                assertEquals(HttpStatusCode.Forbidden, client.post("/api/v1/admin/database/import") { bearerAuth(listenerToken) }.status)
                val changelogHeaders = Headers.build {
                    append(HttpHeaders.ContentDisposition, "form-data; name=\"file\"; filename=\"import.xml\"")
                }
                val imported = client.post("/api/v1/admin/database/import") {
                    bearerAuth(adminToken)
                    setBody(MultiPartFormDataContent(formData {
                        append("file", "<databaseChangeLog/>".toByteArray(), changelogHeaders)
                    }))
                }
                assertEquals(HttpStatusCode.Accepted, imported.status, imported.bodyAsText())
                Mockito.verify(database).importDB(anyPath())
                val unsafeHeaders = Headers.build {
                    append(HttpHeaders.ContentDisposition, "form-data; name=\"file\"; filename=\"../outside.xml\"")
                }
                val traversal = client.post("/api/v1/admin/database/import") {
                    bearerAuth(adminToken)
                    setBody(MultiPartFormDataContent(formData {
                        append("file", "<databaseChangeLog/>".toByteArray(), unsafeHeaders)
                    }))
                }
                assertEquals(HttpStatusCode.BadRequest, traversal.status)
                Mockito.verify(database, Mockito.times(1)).importDB(anyPath())
                }
            } finally {
                if (previousHome == null) System.clearProperty("kordinator.home") else System.setProperty("kordinator.home", previousHome)
            }
        }
    }

    private suspend fun assertDatabaseSettingsBodyError(client: io.ktor.client.HttpClient, adminToken: String) {
        val invalid = client.put("/api/v1/admin/settings/database") {
            bearerAuth(adminToken)
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(HttpStatusCode.BadRequest, invalid.status)
        assertTrue(invalid.bodyAsText().contains("\"code\":\"invalid_request\""))
        assertTrue(invalid.bodyAsText().contains("Expected a JSON database settings object"))
        val unauthorized = client.put("/api/v1/admin/settings/database") {
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(HttpStatusCode.Unauthorized, unauthorized.status)
    }
}

private fun anyPath(): Path = Mockito.any(Path::class.java) ?: Path.of(".")
