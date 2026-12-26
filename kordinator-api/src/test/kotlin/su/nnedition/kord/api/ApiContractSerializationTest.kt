package su.nnedition.kord.api

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.module.auth.CompletePasswordRecoveryRequest
import su.nnedition.kord.api.module.auth.LoginRequest
import su.nnedition.kord.api.module.auth.LoginResponse
import su.nnedition.kord.api.module.auth.PasswordRecoveryAcceptedResponse
import su.nnedition.kord.api.module.auth.PasswordRecoveryRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ApiContractSerializationTest {
    private val json = Json { encodeDefaults = true }

    @Test
    fun apiErrorKeepsItsWireContract() {
        val error = ApiError.invalidRequest("Ошибка")
        val expected = """{"code":"invalid_request","message":"Ошибка"}"""
        assertEquals(expected, json.encodeToString(error))
        assertEquals(error, json.decodeFromString<ApiError>(expected))
        assertEquals("unavailable", ApiError.unavailable("message").code)
        assertEquals("forbidden", ApiError.forbidden("message").code)
    }

    @Test
    fun loginAndRecoveryRequestsKeepTheirWireContract() {
        val login = LoginRequest("fixture", "fixture-password")
        val loginJson = """{"username":"fixture","password":"fixture-password"}"""
        assertEquals(loginJson, json.encodeToString(login))
        assertEquals(login, json.decodeFromString<LoginRequest>(loginJson))
        val recovery = PasswordRecoveryRequest("fixture@example.invalid")
        val recoveryJson = """{"email":"fixture@example.invalid"}"""
        assertEquals(recoveryJson, json.encodeToString(recovery))
        assertEquals(recovery, json.decodeFromString<PasswordRecoveryRequest>(recoveryJson))
        val complete = CompletePasswordRecoveryRequest("fixture-token", "new-fixture-password")
        val completeJson = """{"token":"fixture-token","newPassword":"new-fixture-password"}"""
        assertEquals(completeJson, json.encodeToString(complete))
        assertEquals(complete, json.decodeFromString<CompletePasswordRecoveryRequest>(completeJson))
        assertFailsWith<SerializationException> {
            json.decodeFromString<LoginRequest>("""{"username":"fixture"}""")
        }
    }

    @Test
    fun responsesKeepDefaultsAndPublicSerializerNames() {
        val login = LoginResponse("fixture-token", expiresAt = "2026-01-01T00:00:00Z")
        val loginJson = """{"accessToken":"fixture-token","tokenType":"Bearer","expiresAt":"2026-01-01T00:00:00Z"}"""
        assertEquals(loginJson, json.encodeToString(login))
        assertEquals(login, json.decodeFromString<LoginResponse>(loginJson))
        assertEquals(login, json.decodeFromString<LoginResponse>(
            """{"accessToken":"fixture-token","expiresAt":"2026-01-01T00:00:00Z"}""",
        ))
        val accepted = PasswordRecoveryAcceptedResponse()
        val acceptedJson = """{"message":"If an enabled account uses that email, password reset instructions will be sent."}"""
        assertEquals(acceptedJson, json.encodeToString(accepted))
        assertEquals(accepted, json.decodeFromString<PasswordRecoveryAcceptedResponse>("{}"))
        assertEquals(accepted, json.decodeFromString<PasswordRecoveryAcceptedResponse>(acceptedJson))
        assertEquals("su.nnedition.kord.api.error.ApiError", ApiError::class.java.name)
        assertEquals("su.nnedition.kord.api.module.auth.LoginResponse", LoginResponse::class.java.name)
    }

    @Test
    fun standaloneApiDoesNotLoadServerOrPersistenceClasses() {
        for (name in listOf(
            "su.nnedition.kord.Kordinator",
            "io.ktor.server.application.ApplicationCall",
            "org.apache.lucene.index.IndexWriter",
            "com.zaxxer.hikari.HikariDataSource",
        )) {
            assertFailsWith<ClassNotFoundException> {
                Class.forName(name, false, ApiError::class.java.classLoader)
            }
        }
    }
}
