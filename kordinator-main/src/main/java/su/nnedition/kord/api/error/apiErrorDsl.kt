package su.nnedition.kord.api.error

import io.ktor.server.response.respond
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.routing.RoutingCall

suspend fun RoutingCall.respondError(apiError: ApiError, status: HttpStatusCode) {
    this.respond(status, apiError)
}

suspend fun ApplicationCall.respondInvalidRequest(message: String) {
    this.respond(HttpStatusCode.BadRequest, ApiError.invalidRequest(message))
}

suspend fun ApplicationCall.respondUnavailable(message: String) {
    this.respond(HttpStatusCode.ServiceUnavailable, ApiError.unavailable(message))
}

suspend fun ApplicationCall.respondForbidden(message: String) {
    this.respond(HttpStatusCode.Forbidden, ApiError.forbidden(message))
}