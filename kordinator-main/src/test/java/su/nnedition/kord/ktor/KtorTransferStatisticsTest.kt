package su.nnedition.kord.ktor

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.domain.Player
import su.nnedition.kord.domain.TransferStatus
import su.nnedition.kord.service.StatusService
import su.nnedition.kord.domain.user.TransferKind
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import org.mockito.Mockito
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.MonitoringServices
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KtorTransferStatisticsTest {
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
            val player = Player().apply { username = "admin"; type = "test-client"; name = "Test player" }
            val transfer = TransferStatus(player).apply {
                externalFile = Path.of("/music/private/song.mp3")
                addBytesTransferred(123)
            }
            val statuses = Mockito.mock(StatusService::class.java)
            Mockito.`when`(statuses.getAllStreamStatuses()).thenReturn(listOf(transfer))
            Mockito.`when`(statuses.getAllDownloadStatuses()).thenReturn(emptyList())
            Mockito.`when`(statuses.getAllUploadStatuses()).thenReturn(emptyList())
            Mockito.`when`(statuses.getActivePlays()).thenReturn(emptyList())
            Mockito.`when`(statuses.getInactivePlays()).thenReturn(emptyList())
            auth.transferStatistics.record(adminId, TransferKind.STREAM, 1234)
            auth.transferStatistics.record(adminId, TransferKind.DOWNLOAD, 56)
            auth.transferStatistics.record(adminId, TransferKind.UPLOAD, 7)

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        monitoring = MonitoringServices(status = statuses),
                    )
                    configureApiRouting(api)
                }

                val transfers = client.get("/api/v1/admin/transfer-statistics") { bearerAuth(token) }
                assertEquals(HttpStatusCode.OK, transfers.status)
                assertEquals("no-store", transfers.headers["Cache-Control"])
                val body = transfers.bodyAsText()
                assertTrue(body.contains("\"type\":\"stream\""))
                assertTrue(body.contains("\"path\":\"song.mp3\""))
                assertTrue(body.contains("\"bytesTransferred\":123"))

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
