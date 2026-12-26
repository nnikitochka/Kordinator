package su.nnedition.kord.ktor

import io.ktor.client.request.accept
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.error.respondError
import su.nnedition.kord.api.error.respondErrorJson
import su.nnedition.kord.api.error.respondForbidden
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.serialization.KordinatorJson
import kotlin.test.Test
import kotlin.test.assertEquals

class ApiErrorDslTest {
    @Test
    fun negotiatedErrorsKeepExplicitStatusAndLiteralValues() = testApplication {
        application {
            install(ContentNegotiation) { json(KordinatorJson.api) }
            routing {
                get("/error/{status}") {
                    val status = HttpStatusCode.fromValue(requireNotNull(call.parameters["status"]).toInt())
                    call.respondError("custom\"code", "Ошибка \"файла\" \\ путь\nстрока", status)
                }
            }
        }

        for (status in listOf(400, 403, 422, 499, 503)) {
            val response = client.get("/error/$status") { accept(ContentType.Application.Json) }
            assertEquals(status, response.status.value)
            assertEquals("application/json", response.headers[HttpHeaders.ContentType]?.substringBefore(';'))
            assertEquals(
                """{"code":"custom\"code","message":"Ошибка \"файла\" \\ путь\nстрока"}""",
                response.bodyAsText(),
            )
        }
    }

    @Test
    fun existingHelpersPreserveTheirErrorCodesAndStatuses() = testApplication {
        application {
            install(ContentNegotiation) { json(KordinatorJson.api) }
            routing {
                get("/invalid") { call.respondInvalidRequest("message") }
                get("/unavailable") { call.respondUnavailable("message") }
                get("/forbidden") { call.respondForbidden("message") }
                get("/legacy") { call.respondError(ApiError("legacy", "message"), HttpStatusCode.Conflict) }
            }
        }

        val cases = listOf(
            Triple("invalid", HttpStatusCode.BadRequest, "invalid_request"),
            Triple("unavailable", HttpStatusCode.ServiceUnavailable, "unavailable"),
            Triple("forbidden", HttpStatusCode.Forbidden, "forbidden"),
            Triple("legacy", HttpStatusCode.Conflict, "legacy"),
        )
        for ((path, status, code) in cases) {
            val response = client.get("/$path") { accept(ContentType.Application.Json) }
            assertEquals(status, response.status)
            assertEquals("application/json", response.headers[HttpHeaders.ContentType]?.substringBefore(';'))
            assertEquals("""{"code":"$code","message":"message"}""", response.bodyAsText())
        }
    }

    @Test
    fun forcedJsonPreservesCallerFormattingAndHeadersDespiteAccept() = testApplication {
        val prettyJson = Json { prettyPrint = true }
        application {
            install(ContentNegotiation) { json(KordinatorJson.api) }
            routing {
                get("/forced") {
                    call.response.headers.append(HttpHeaders.CacheControl, "no-store")
                    call.respondErrorJson("invalid_import", "Ошибка \"файла\"", HttpStatusCode.BadRequest, prettyJson)
                }
            }
        }

        val response = client.get("/forced") { accept(ContentType.Text.Plain) }
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("application/json", response.headers[HttpHeaders.ContentType]?.substringBefore(';'))
        assertEquals("no-store", response.headers[HttpHeaders.CacheControl])
        assertEquals(
            """
            {
                "code": "invalid_import",
                "message": "Ошибка \"файла\""
            }
            """.trimIndent(),
            response.bodyAsText(),
        )
    }
}
