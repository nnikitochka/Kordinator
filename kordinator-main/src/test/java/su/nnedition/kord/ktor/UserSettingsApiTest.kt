package su.nnedition.kord.ktor

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import su.nnedition.kord.api.module.user.profile.UserSettingsResponse
import su.nnedition.kord.api.module.user.profile.UserSettingsVisibility
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.domain.user.UserSettings
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.dao.settings.LocalUserSettingsStore
import su.nnedition.kord.service.ScrobbleService
import su.nnedition.kord.service.ScrobblingSettingsService
import org.mockito.Mockito
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import su.nnedition.kord.api.services.PlaybackServices
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

class UserSettingsApiTest {
    @Test
    fun profileJsonBodyErrorsReturnInvalidRequest() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_profile_body_errors"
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
            val settings = Mockito.mock(SettingsService::class.java)

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        admin = AdminServices(settings = settings),
                    )
                    configureApiRouting(api)
                }
                assertProfileRequestBodyErrors(client, adminToken)
            }
        }
    }

    @Test
    fun settingsBelongToAuthenticatedUserAndUpdateValidatesBeforeSaving() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_user_settings"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })
        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val auth = LocalAuthService(LocalAuthDao(dataSource))
            val adminId = auth.createInitialAdmin("admin", "a strong password for tests")
            val adminToken = auth.login("admin", "a strong password for tests")!!.token
            val settings = Mockito.mock(SettingsService::class.java)
            val userSettings = UserSettings("admin")
            userSettings.showSideBar = true
            Mockito.`when`(settings.getUserSettings(adminId, "admin")).thenReturn(userSettings)
            Mockito.doAnswer { invocation ->
                invocation.getArgument<(UserSettings) -> Unit>(1).invoke(userSettings)
                userSettings
            }.`when`(settings).modifyUserSettings(Mockito.eq(adminId), anyMutation())
            val scrobbleService = Mockito.mock(ScrobbleService::class.java)
            val scrobblingSettings = Mockito.mock(ScrobblingSettingsService::class.java)
            Mockito.`when`(scrobbleService.settings).thenReturn(scrobblingSettings)

            testApplication {
                application {
                    val api = ApiContext(
                        accounts = AccountServices(auth = auth),
                        playback = PlaybackServices(scrobbling = scrobbleService),
                        admin = AdminServices(settings = settings),
                    )
                    configureApiRouting(api)
                }

                assertEquals(HttpStatusCode.OK, client.get("/api/v1/me/settings") { bearerAuth(adminToken) }.status)
                val updated = client.patch("/api/v1/me/settings") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"nowPlayingAllowed":true,"paginationSizeFiles":40,"listenBrainzUrl":"https://listen.example"}""")
                }
                assertEquals(HttpStatusCode.OK, updated.status)
                assertTrue(userSettings.nowPlayingAllowed)
                assertEquals(40, userSettings.paginationSizeFiles)
                Mockito.verify(scrobblingSettings).updateOptions(Mockito.anyLong(), Mockito.isNull(), Mockito.isNull(), Mockito.eq("https://listen.example"))
                assertTrue(updated.bodyAsText().contains("\"nowPlayingAllowed\":true"))
                Mockito.verify(settings).modifyUserSettings(Mockito.eq(adminId), anyMutation())

                val invalid = client.patch("/api/v1/me/settings") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"showSideBar":false,"paginationSizeFiles":0}""")
                }
                assertEquals(HttpStatusCode.BadRequest, invalid.status)
                assertTrue(userSettings.showSideBar)
                Mockito.verify(settings, Mockito.times(1)).modifyUserSettings(Mockito.eq(adminId), anyMutation())
                assertFalse(invalid.bodyAsText().isEmpty())

                val appearance = client.patch("/api/v1/me/settings") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"themeId":"client-dark","locale":"sr-Latn-RS"}""")
                }
                assertEquals(HttpStatusCode.OK, appearance.status)
                assertTrue(appearance.bodyAsText().contains("\"themeId\":\"client-dark\""))
                assertTrue(appearance.bodyAsText().contains("\"locale\":\"sr-Latn-RS\""))
                assertEquals("client-dark", userSettings.themeId)
                assertEquals("sr-Latn-RS", userSettings.locale?.toLanguageTag())

                for (body in listOf(
                    """{"themeId":"../theme"}""",
                    """{"themeId":"\u0000"}""",
                    """{"locale":"en-"}""",
                    """{"themeId":"${"a".repeat(129)}"}""",
                )) {
                    val rejected = client.patch("/api/v1/me/settings") {
                        bearerAuth(adminToken)
                        contentType(ContentType.Application.Json)
                        setBody(body)
                    }
                    assertEquals(HttpStatusCode.BadRequest, rejected.status)
                    assertEquals("client-dark", userSettings.themeId)
                    assertEquals("sr-Latn-RS", userSettings.locale?.toLanguageTag())
                }
                Mockito.verify(settings, Mockito.times(2)).modifyUserSettings(Mockito.eq(adminId), anyMutation())

                val clearLocale = client.patch("/api/v1/me/settings") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"locale":""}""")
                }
                assertEquals(HttpStatusCode.OK, clearLocale.status)
                assertNull(userSettings.locale)
                assertEquals("client-dark", userSettings.themeId)
                val clearedTheme = client.patch("/api/v1/me/settings") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"themeId":""}""")
                }
                assertEquals(HttpStatusCode.OK, clearedTheme.status)
                assertNull(userSettings.themeId)
                assertNull(userSettings.locale)

                userSettings.mainVisibility.genreVisible = true
                userSettings.playlistVisibility.yearVisible = true
                val visibility = client.patch("/api/v1/me/settings") {
                    bearerAuth(adminToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"mainVisibility":{"trackNumberVisible":true,"artistVisible":false}}""")
                }
                assertEquals(HttpStatusCode.OK, visibility.status)
                val wire = Json.decodeFromString<UserSettingsResponse>(visibility.bodyAsText())
                assertEquals(UserSettingsVisibility(trackNumberVisible = true, artistVisible = false), wire.mainVisibility)
                assertTrue(userSettings.mainVisibility.trackNumberVisible)
                assertFalse(userSettings.mainVisibility.artistVisible)
                assertFalse(userSettings.mainVisibility.genreVisible)
                assertTrue(userSettings.playlistVisibility.yearVisible)
                assertTrue(wire.playlistVisibility.yearVisible)
            }
        }
    }

    @Test
    fun clientLocaleAndThemeSurvivePersistedSettingsReload() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_locale_storage"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        })
        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val adminId = LocalAuthService(LocalAuthDao(dataSource))
                .createInitialAdmin("admin", "a strong password for tests")
            val store = LocalUserSettingsStore(dataSource)
            for (tag in listOf("zh-Hans", "zh-Hant", "en-u-nu-latn", "en-US-a-foo-u-nu-thai", "sr-Latn-RS", "abcd-US", "ru-RU")) {
                val locale = Locale.forLanguageTag(tag)
                store.modify(adminId) {
                    it.themeId = "client-theme"
                    it.locale = locale
                }
                val loaded = LocalUserSettingsStore(dataSource).get(adminId, "admin")
                assertEquals(locale, loaded.locale)
                assertEquals("client-theme", loaded.themeId)
            }
        }
    }

    @Test
    fun parallelProfilePreferenceUpdatesPreserveBothChanges() {
        val dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:hsqldb:mem:kordinator_parallel_user_settings"
            driverClassName = "org.hsqldb.jdbc.JDBCDriver"
            username = "sa"
            password = ""
            maximumPoolSize = 3
        })
        dataSource.use {
            KordinatorDatabase.migrate(dataSource)
            val adminId = LocalAuthService(LocalAuthDao(dataSource)).createInitialAdmin("admin", "a strong password for tests")
            val store = LocalUserSettingsStore(dataSource)
            val executor = Executors.newFixedThreadPool(2)
            val start = CountDownLatch(1)
            try {
                val sideBarUpdate = executor.submit {
                    start.await()
                    store.modify(adminId) { it.showSideBar = true }
                }
                val listViewUpdate = executor.submit {
                    start.await()
                    store.modify(adminId) { it.viewAsList = true }
                }
                start.countDown()
                sideBarUpdate.get()
                listViewUpdate.get()
            } finally {
                executor.shutdownNow()
            }
            val result = store.get(adminId, "admin")
            assertTrue(result.showSideBar)
            assertTrue(result.viewAsList)
        }
    }

    private suspend fun assertProfileRequestBodyErrors(client: io.ktor.client.HttpClient, adminToken: String) {
        val invalidSettingsBody = client.patch("/api/v1/me/settings") {
            bearerAuth(adminToken)
            contentType(ContentType.Application.Json)
            setBody("""{"paginationSizeFiles":"wrong type"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, invalidSettingsBody.status)
        assertTrue(invalidSettingsBody.bodyAsText().contains("\"code\":\"invalid_request\""))
        assertTrue(invalidSettingsBody.bodyAsText().contains("Expected a JSON object with user setting fields"))

        val invalidPasswordContentType = client.put("/api/v1/me/password") {
            bearerAuth(adminToken)
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(HttpStatusCode.BadRequest, invalidPasswordContentType.status)
        assertTrue(invalidPasswordContentType.bodyAsText().contains("\"code\":\"invalid_request\""))
        assertTrue(invalidPasswordContentType.bodyAsText().contains("Expected currentPassword and newPassword"))

        val unauthorizedMalformedSettings = client.patch("/api/v1/me/settings") {
            contentType(ContentType.Text.Plain)
            setBody("not json")
        }
        assertEquals(HttpStatusCode.Unauthorized, unauthorizedMalformedSettings.status)
    }
}

private fun anyMutation(): (UserSettings) -> Unit {
    Mockito.any<kotlin.jvm.functions.Function1<UserSettings, Unit>>()
    return {}
}
