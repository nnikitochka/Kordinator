package su.nnedition.kord.api.error

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.RoutingCall
import kotlinx.serialization.json.Json

suspend fun ApplicationCall.respondError(code: String, message: String, status: HttpStatusCode) {
    respond(status, ApiError(code, message))
}

/** Отправляет JSON напрямую, сохраняя настройки сериализации вызывающего кода независимо от Accept. */
suspend fun ApplicationCall.respondErrorJson(code: String, message: String, status: HttpStatusCode, json: Json) {
    respondText(json.encodeToString(ApiError(code, message)), ContentType.Application.Json, status)
}

suspend fun RoutingCall.respondError(apiError: ApiError, status: HttpStatusCode) {
    this.respond(status, apiError)
}

suspend fun ApplicationCall.respondInvalidRequest(message: String) {
    respondError("invalid_request", message, HttpStatusCode.BadRequest)
}

suspend fun ApplicationCall.respondUnavailable(message: String) {
    respondError("unavailable", message, HttpStatusCode.ServiceUnavailable)
}

suspend fun ApplicationCall.respondForbidden(message: String) {
    respondError("forbidden", message, HttpStatusCode.Forbidden)
}
