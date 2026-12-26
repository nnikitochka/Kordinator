package su.nnedition.kord.api.module.admin.audit

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.post
import io.ktor.server.request.receive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.respondForbidden
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.toResponse
import su.nnedition.kord.audit.AuditEventFilter
import su.nnedition.kord.audit.AuditResult
import su.nnedition.kord.audit.InitiatorType
import su.nnedition.kord.audit.AuditCursor
import su.nnedition.kord.security.LocalUserPrincipal
import java.time.Instant

fun Route.adminEventJournalRoutes(context: ApiContext) {
    get("/admin/event-journal/settings") {
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") return@get call.respondForbidden("Administrator role required")
        val archive = context.audit.archives ?: return@get call.respondUnavailable("Event journal archive is not configured")
        call.respondJson(withContext(Dispatchers.IO) { archive.settings().toResponse() })
    }
    put("/admin/event-journal/settings") {
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val actor = call.principal<LocalUserPrincipal>() ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") return@put call.respondForbidden("Administrator role required")
        val archive = context.audit.archives ?: return@put call.respondUnavailable("Event journal archive is not configured")
        val request = runCatching { call.receive<EventJournalArchiveSettingsRequest>() }.getOrNull()
            ?: return@put call.respondInvalidRequest("Invalid archive settings")
        val updated = runCatching { withContext(Dispatchers.IO) { archive.updateSettings(request.archivePath, request.hotDays, actor.id.toString(), actor.username) } }.getOrNull()
            ?: return@put call.respondInvalidRequest("Archive settings are invalid or the path is unavailable")
        call.respondJson(updated.toResponse())
    }
    post("/admin/event-journal/archive") {
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val actor = call.principal<LocalUserPrincipal>() ?: return@post call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") return@post call.respondForbidden("Administrator role required")
        val archive = context.audit.archives ?: return@post call.respondUnavailable("Event journal archive is not configured")
        archive.trigger(actor.id.toString(), actor.username)
        call.respondJson(archive.settings().toResponse(), HttpStatusCode.Accepted)
    }
    get("/admin/event-journal") {
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondForbidden("Administrator role required")
            return@get
        }
        val store = context.audit.store
            ?: return@get call.respondUnavailable("Event journal is not configured")
        val cursorValue = call.request.queryParameters["cursor"]
        val cursor = AuditCursor.decode(cursorValue)
        if (cursorValue != null && cursor == null) return@get call.respondInvalidRequest("Invalid cursor")
        fun instant(name: String): Instant? = call.request.queryParameters[name]?.let(Instant::parse)
        val filter = try {
            AuditEventFilter(
                before = cursor,
                from = instant("from"),
                to = instant("to"),
                category = call.request.queryParameters["category"],
                initiatorType = call.request.queryParameters["initiatorType"]?.let(InitiatorType::valueOf),
                initiator = call.request.queryParameters["initiator"],
                target = call.request.queryParameters["target"],
                result = call.request.queryParameters["result"]?.let(AuditResult::valueOf),
                limit = call.request.queryParameters["limit"]?.toInt() ?: 50,
            )
        } catch (_: Exception) {
            return@get call.respondInvalidRequest("Invalid event journal filter")
        }
        val from = filter.from
        val to = filter.to
        if (from != null && to != null && from > to) {
            return@get call.respondInvalidRequest("from must not be after to")
        }
        val page = withContext(Dispatchers.IO) { store.list(filter) }
        call.respondJson(page.toResponse())
    }
}
