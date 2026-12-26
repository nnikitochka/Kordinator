package su.nnedition.kord.ktor

import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AuditServices
import su.nnedition.kord.api.services.LibraryServices
import su.nnedition.kord.api.services.PlaybackServices
import su.nnedition.kord.audit.EventJournalArchiveService
import su.nnedition.kord.domain.library.LibraryScan
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.security.PasswordRecoveryService
import su.nnedition.kord.service.VideoPlaybackSessionService
import su.nnedition.kord.service.library.scan.LibraryScanService
import su.nnedition.kord.service.media.MediaFileService

class ApiContextTest {
    @Test
    fun archiveSuppliesBothJournalInterfaces() {
        val archive = mock(EventJournalArchiveService::class.java)
        val audit = AuditServices(archives = archive)
        assertSame(archive, audit.recorder)
        assertSame(archive, audit.store)
    }

    @Test
    fun onlyPublicRoutesAreInstalledWithoutAuthentication() = testApplication {
        application { configureApiRouting() }
        assertEquals(HttpStatusCode.OK, client.get("/api/v1/health").status)
        assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/admin/health").status)
        assertEquals(HttpStatusCode.NotFound, client.post("/api/v1/auth/login").status)
    }

    @Test
    fun recoveryLimitsBelongToEachApplication() {
        val recovery = mock(PasswordRecoveryService::class.java)
        val api = ApiContext(accounts = AccountServices(auth = mock(LocalAuthService::class.java), passwordRecovery = recovery))
        repeat(2) {
            testApplication {
                application { configureApiRouting(api) }
                repeat(6) {
                    val response = client.post("/api/v1/auth/password-recovery") {
                        contentType(ContentType.Application.Json)
                        setBody("""{"email":"listener@example.org"}""")
                    }
                    assertEquals(HttpStatusCode.Accepted, response.status)
                }
            }
        }
        verify(recovery, times(10)).request("listener@example.org")
        verify(recovery, times(2)).close()
    }

    @Test
    fun shutdownStopsVideoAndInterruptsAnActiveScan() {
        val auth = mock(LocalAuthService::class.java)
        val scans = mock(LibraryScanService::class.java)
        val video = mock(VideoPlaybackSessionService::class.java)
        val started = CountDownLatch(1)
        val interrupted = CountDownLatch(1)
        val scan = LibraryScan("job", 1, "QUEUED", 0, 0, Instant.now(), null)
        doReturn(LocalUserPrincipal(1, "owner", "ADMIN")).`when`(auth).authenticate("session")
        doReturn(scan).`when`(scans).enqueue(1)
        doAnswer {
            started.countDown()
            try {
                CountDownLatch(1).await(15, TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
                interrupted.countDown()
            }
            null
        }.`when`(scans).run(scan.id)
        testApplication {
            application {
                val api = ApiContext(
                    accounts = AccountServices(auth = auth),
                    library = LibraryServices(files = mock(MediaFileService::class.java), scans = scans),
                    playback = PlaybackServices(video = video),
                )
                configureApiRouting(api)
            }
            val path = "/api/v1/admin/libraries/1/scan"
            assertEquals(HttpStatusCode.Unauthorized, client.post(path).status)
            assertEquals(HttpStatusCode.Accepted, client.post(path) { bearerAuth("session") }.status)
            assertTrue(started.await(5, TimeUnit.SECONDS))
        }
        assertTrue(interrupted.await(5, TimeUnit.SECONDS))
        verify(video).close()
    }
}
