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
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.audit.AuditEventFilter
import su.nnedition.kord.audit.AuditResult
import su.nnedition.kord.audit.InitiatorType
import su.nnedition.kord.audit.JdbcAuditEventStore
import su.nnedition.kord.security.LocalUserPrincipal
import java.time.Instant

fun Route.adminEventJournalRoutes(context: ApiContext) {
    get("/admin/event-journal/settings") {
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") return@get call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
        val archive = context.eventJournalArchiveService ?: return@get call.respondJson(ApiError("unavailable", "Event journal archive is not configured"), HttpStatusCode.ServiceUnavailable)
        call.respondJson(withContext(Dispatchers.IO) { archive.settings() })
    }
    put("/admin/event-journal/settings") {
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val actor = call.principal<LocalUserPrincipal>() ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") return@put call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
        val archive = context.eventJournalArchiveService ?: return@put call.respondJson(ApiError("unavailable", "Event journal archive is not configured"), HttpStatusCode.ServiceUnavailable)
        val request = runCatching { call.receive<EventJournalArchiveSettingsRequest>() }.getOrNull()
            ?: return@put call.respondJson(ApiError("invalid_request", "Invalid archive settings"), HttpStatusCode.BadRequest)
        val updated = runCatching { withContext(Dispatchers.IO) { archive.updateSettings(request.archivePath, request.hotDays, actor.id.toString(), actor.username) } }.getOrNull()
            ?: return@put call.respondJson(ApiError("invalid_request", "Archive settings are invalid or the path is unavailable"), HttpStatusCode.BadRequest)
        call.respondJson(updated)
    }
    post("/admin/event-journal/archive") {
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val actor = call.principal<LocalUserPrincipal>() ?: return@post call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") return@post call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
        val archive = context.eventJournalArchiveService ?: return@post call.respondJson(ApiError("unavailable", "Event journal archive is not configured"), HttpStatusCode.ServiceUnavailable)
        archive.trigger(actor.id.toString(), actor.username)
        call.respondJson(archive.settings(), HttpStatusCode.Accepted)
    }
    get("/admin/event-journal") {
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@get
        }
        val store = context.auditEventStore
            ?: return@get call.respondJson(ApiError("unavailable", "Event journal is not configured"), HttpStatusCode.ServiceUnavailable)
        val cursorValue = call.request.queryParameters["cursor"]
        val cursor = JdbcAuditEventStore.decodeCursor(cursorValue)
        if (cursorValue != null && cursor == null) return@get call.respondJson(ApiError("invalid_request", "Invalid cursor"), HttpStatusCode.BadRequest)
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
            return@get call.respondJson(ApiError("invalid_request", "Invalid event journal filter"), HttpStatusCode.BadRequest)
        }
        if (filter.from != null && filter.to != null && filter.from > filter.to) {
            return@get call.respondJson(ApiError("invalid_request", "from must not be after to"), HttpStatusCode.BadRequest)
        }
        val page = withContext(Dispatchers.IO) { store.list(filter) }
        call.respondJson(AuditEventPageResponse.from(page))
    }
}
