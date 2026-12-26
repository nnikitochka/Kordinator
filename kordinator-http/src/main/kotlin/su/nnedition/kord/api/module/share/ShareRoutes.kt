package su.nnedition.kord.api.module.share

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import java.time.Instant
import kotlinx.coroutines.withContext
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.respondError
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.authDispatcher
import su.nnedition.kord.api.scanDispatcher
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.toResponse

fun Route.shareRoutes(
    context: ApiContext
) {
    get("/shares") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val service = context.collection.shares ?: return@get call.respondUnavailable("Share storage is not configured")
        val shares = withContext(authDispatcher) { service.list(actor.id) }
        call.respondJson(shares.map { it.toResponse(null, emptyList()) })
    }
    post("/shares") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@post call.respond(HttpStatusCode.Unauthorized)
        val service = context.collection.shares ?: return@post call.respondUnavailable(
            "Share storage is not configured",
        )
        val catalog = context.catalog.media ?: return@post call.respondUnavailable("Track catalog is not configured")
        val request = call.receiveJsonRequest<CreateShareRequest>("Expected trackIds, optional description and expiresAt") ?: return@post
        val expiresAt = try {
            request.expiresAt?.let(Instant::parse)
        } catch (_: Exception) {
            call.respondError("invalid_expiration", "expiresAt must be an ISO-8601 timestamp", HttpStatusCode.BadRequest)
            return@post
        }
        try {
            val share = withContext(scanDispatcher) {
                service.create(actor.id, request.trackIds, request.description, expiresAt, actor.catalogLibraryScope())
            }
            val tracks = withContext(scanDispatcher) { catalog.tracksByCoreIds(share.trackIds, actor.catalogLibraryScope()) }
            call.respondJson(share.toResponse(share.token, tracks.map { it.toResponse() }), HttpStatusCode.Created)
        } catch (failure: IllegalArgumentException) {
            call.respondError("invalid_share", failure.message ?: "Share request is invalid", HttpStatusCode.BadRequest)
        }
    }
    put("/shares/{id}") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@put call.respond(HttpStatusCode.Unauthorized)
        val service = context.collection.shares ?: return@put call.respondUnavailable("Share storage is not configured")
        val id = call.parameters["id"]?.toLongOrNull()?.takeIf { it >= 0 }
                ?: return@put call.respondInvalidRequest("Share ID must be non-negative")
        val request = call.receiveJsonRequest<UpdateShareRequest>("Expected description and expiresAt") ?: return@put
        val expiresAt = try {
            request.expiresAt?.let(Instant::parse)
        } catch (_: Exception) {
            call.respondError("invalid_expiration", "expiresAt must be an ISO-8601 timestamp", HttpStatusCode.BadRequest)
            return@put
        }
        try {
            val updated = withContext(authDispatcher) { service.update(actor.id, id, request.description, expiresAt) }
            if (!updated) call.respond(HttpStatusCode.NotFound)
            else call.respondJson(requireNotNull(withContext(authDispatcher) { service.get(actor.id, id) }).toResponse(null, emptyList()))
        } catch (failure: IllegalArgumentException) {
            call.respondError("invalid_share", failure.message ?: "Share request is invalid", HttpStatusCode.BadRequest)
        }
    }
    delete("/shares/{id}") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@delete call.respond(HttpStatusCode.Unauthorized)
        val service = context.collection.shares ?: return@delete call.respondUnavailable(
            "Share storage is not configured",
        )
        val id = call.parameters["id"]?.toLongOrNull()?.takeIf { it >= 0 }
                ?: return@delete call.respondInvalidRequest("Share ID must be non-negative")
        val deleted = withContext(authDispatcher) {
            service.delete(actor.id, id)
        }
        if (deleted) call.respond(HttpStatusCode.NoContent)
        else call.respond(HttpStatusCode.NotFound)
    }
}
