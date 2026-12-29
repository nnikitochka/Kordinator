package su.nnedition.kord.api.module.listening

import su.nnedition.kord.api.module.player.requirePlayer
import su.nnedition.kord.service.playback.PlayerRegistry
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.error.respondError
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.listening.ListeningConflict
import su.nnedition.kord.domain.listening.ListeningIntervalEvent
import su.nnedition.kord.service.listening.ListeningService
import java.util.UUID

fun Route.listeningRoutes(players: PlayerRegistry?, service: ListeningService?, dispatcher: CoroutineDispatcher) {
    get("/listening/history") {
        val listening = service ?: run {
            call.respondUnavailable("Listening session storage is not configured")
            return@get
        }
        val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 50
        if (limit !in 1..100) {
            call.respondInvalidRequest("limit must be between 1 and 100")
            return@get
        }
        val sessions = withContext(dispatcher) {
            listening.history(user.id, user.catalogLibraryScope(), limit)
        }
        call.respondJson(
            ListeningHistoryResponse(
                sessions.map { session ->
                    ListeningSessionResponse(
                        session.sessionId.toString(),
                        session.trackId,
                        session.startedAt.toString(),
                        session.verifiedDurationSeconds?.toLong()?.times(1000L),
                        session.completedListens,
                        session.uniqueCoveredMs,
                        session.totalCoveredMs,
                        session.intervals.map { interval ->
                            ListeningIntervalResponse(
                                interval.eventId.toString(), interval.startMs, interval.endMs, interval.recordedAt.toString(),
                            )
                        },
                        session.playerId,
                    )
                },
            ),
        )
    }

    post("/listening/sessions") {
        val listening = service ?: run {
            call.respondUnavailable("Listening session storage is not configured")
            return@post
        }
        val user = call.principal<LocalUserPrincipal>() ?: return@post call.respond(HttpStatusCode.Unauthorized)
        val playerId = call.requirePlayer(players) ?: return@post
        val request = call.receiveJsonRequest<OpenListeningSessionRequest>("Expected sessionId and trackId") ?: return@post
        val sessionId = try { UUID.fromString(request.sessionId) } catch (_: IllegalArgumentException) {
            call.respondInvalidRequest("sessionId must be a UUID")
            return@post
        }
        if (request.trackId < 0) {
            call.respondInvalidRequest("trackId must be non-negative")
            return@post
        }
        try {
            val opened = withContext(dispatcher) {
                listening.openSession(user.id, sessionId, request.trackId, user.catalogLibraryScope(), playerId)
            }
            if (opened) call.respond(HttpStatusCode.NoContent) else call.respond(HttpStatusCode.NotFound)
        } catch (failure: ListeningConflict) {
            call.respondError("session_conflict", failure.message ?: "Session conflicts with an existing session", HttpStatusCode.Conflict)
        }
    }

    post("/listening/segments") {
        val listening = service ?: run {
            call.respondUnavailable("Listening session storage is not configured")
            return@post
        }
        val user = call.principal<LocalUserPrincipal>() ?: return@post call.respond(HttpStatusCode.Unauthorized)
        val playerId = call.requirePlayer(players) ?: return@post
        val request = call.receiveJsonRequest<RecordListeningIntervalsRequest>("Expected a list of listening interval events") ?: return@post
        val events = try {
            request.events.map {
                ListeningIntervalEvent(UUID.fromString(it.eventId), UUID.fromString(it.sessionId), it.trackId, it.startMs, it.endMs)
            }
        } catch (_: IllegalArgumentException) {
            call.respondInvalidRequest("eventId and sessionId must be UUIDs")
            return@post
        }
        try {
            val accepted = withContext(dispatcher) {
                listening.record(user.id, events, user.catalogLibraryScope(), playerId)
            }
            if (accepted == null) call.respond(HttpStatusCode.NotFound)
            else {
                events.forEach { players?.progress(user, playerId, it.sessionId, it.trackId, it.endMs) }
                call.respondJson(AcceptedListeningEventsResponse(accepted.map(UUID::toString)))
            }
        } catch (failure: ListeningConflict) {
            call.respondError("event_conflict", failure.message ?: "Listening event conflicts with an existing event", HttpStatusCode.Conflict)
        } catch (failure: IllegalArgumentException) {
            call.respondInvalidRequest(failure.message ?: "Listening intervals are invalid")
        }
    }
}
