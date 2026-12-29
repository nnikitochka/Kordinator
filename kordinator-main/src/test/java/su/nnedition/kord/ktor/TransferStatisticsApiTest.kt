package su.nnedition.kord.ktor

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.service.transfer.TransferMonitor
import su.nnedition.kord.domain.user.TransferKind
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.MonitoringServices
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking

class TransferStatisticsApiTest {
    @Test
    fun failedUploadReleasesOnlyItsOwnTransfer() = runBlocking {
        val monitor = TransferMonitor()
        monitor.send("player", TransferKind.STREAM, null, null) { stream ->
            assertFailsWith<IllegalStateException> {
                monitor.upload("admin", "song.mp3", byteArrayOf(1, 2).inputStream()) { input ->
                    input.readBytes()
                    val upload = monitor.snapshot().entries.single { it.value == TransferKind.UPLOAD }.key
                    assertEquals(2L, upload.bytesTransferred)
                    assertEquals("admin", upload.username)
                    error("Upload failed")
                }
            }
            assertEquals(mapOf(stream to TransferKind.STREAM), monitor.snapshot())
        }
        assertTrue(monitor.snapshot().isEmpty())
    }

    @Test
    fun adminCanReadTransferAndUserStatistics() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_transfer_statistics"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })
        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            val adminId = auth.createInitialAdmin("admin", "a strong password for tests")
            val token = auth.login("admin", "a strong password for tests")!!.token
            val playerId = auth.testPlayer(token)
            val monitor = TransferMonitor()
            auth.transferStatistics.record(adminId, TransferKind.DOWNLOAD, 56)
            auth.transferStatistics.record(adminId, TransferKind.UPLOAD, 7)

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        monitoring = MonitoringServices(transfers = monitor),
                    )
                    configureApiRouting(api)
                }

                monitor.send(playerId, TransferKind.STREAM, adminId, auth.transferStatistics) { transfer ->
                    transfer.externalFile = Path.of("/music/private/song.mp3")
                    transfer.addBytesTransferred(123)
                    val transfers = client.get("/api/v1/admin/transfer-statistics") { bearerAuth(token) }
                    assertEquals(HttpStatusCode.OK, transfers.status)
                    assertEquals("no-store", transfers.headers["Cache-Control"])
                    val body = transfers.bodyAsText()
                    assertTrue(body.contains("\"type\":\"stream\""))
                    assertTrue(body.contains("\"path\":\"song.mp3\""))
                    assertTrue(body.contains("\"bytesTransferred\":123"))

                    assertTrue(body.contains("\"playerType\":\"Kord\""))
                    assertTrue(body.contains("\"playerName\":\"test\""))
                    assertTrue(body.contains("\"username\":\"admin\""))
                }
                assertFailsWith<IllegalStateException> {
                    monitor.send(playerId, TransferKind.STREAM, adminId, auth.transferStatistics) { transfer ->
                        transfer.addBytesTransferred(1111)
                        error("Stream interrupted")
                    }
                }
                assertEquals("[]", client.get("/api/v1/admin/transfer-statistics") { bearerAuth(token) }.bodyAsText())
                val users = client.get("/api/v1/admin/user-transfer-statistics") { bearerAuth(token) }
                assertEquals(HttpStatusCode.OK, users.status)
                assertTrue(users.bodyAsText().contains("\"streamed\":1234"))

                val nowPlaying = client.get("/api/v1/now-playing") { bearerAuth(token) }
                assertEquals(HttpStatusCode.OK, nowPlaying.status)
                assertEquals("[]", nowPlaying.bodyAsText())
            }
        }
    }
}
