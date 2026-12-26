package su.nnedition.kord.api.module.admin.settings

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.nnedition.kord.command.GeneralSettingsCommand
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.launchLibraryScan
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.recordAdminChange
import su.nnedition.kord.api.support.saveTranscodingSettings
import su.nnedition.kord.api.support.toCommand
import su.nnedition.kord.api.support.toMusicFolderSettingsResponse
import su.nnedition.kord.api.support.toResponse
import su.nnedition.kord.api.support.updateAdvancedSettings
import su.nnedition.kord.api.support.validateGeneralSettings

fun Route.adminSettingsRoutes(
    context: ApiContext,
    scanScope: CoroutineScope?,
) {
    get("/admin/settings/general") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@get
        }
        val service = context.generalSettingsService
            ?: return@get call.respondJson(
            ApiError(
                "unavailable",
                "General settings are not configured"
            ), HttpStatusCode.ServiceUnavailable)
        call.respondJson(withContext(Dispatchers.IO) { service.settings })
    }
    put("/admin/settings/general") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@put
        }
        val service = context.generalSettingsService
            ?: return@put call.respondJson(
            ApiError(
                "unavailable",
                "General settings are not configured"
            ), HttpStatusCode.ServiceUnavailable)
        val command = call.receiveJsonRequest<GeneralSettingsCommand>("Expected a JSON general settings object") ?: return@put
        try {
            validateGeneralSettings(command, service)
            withContext(Dispatchers.IO) { service.save(command) }
            context.recordAdminChange(actor, "settings", "general_updated", "server")
            call.respond(HttpStatusCode.NoContent)
        } catch (failure: IllegalArgumentException) {
            call.respondJson(ApiError("invalid_request", failure.message ?: "Invalid general settings"), HttpStatusCode.BadRequest)
        }
    }
    get("/admin/settings/transcoding") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@get
        }
        val service = context.transcodingService
            ?: return@get call.respondJson(
            ApiError(
                "unavailable",
                "Transcoding settings are not configured"
            ), HttpStatusCode.ServiceUnavailable)
        val settings = context.settingsService
            ?: return@get call.respondJson(ApiError("unavailable", "Settings are not configured"), HttpStatusCode.ServiceUnavailable)
        call.respondJson(withContext(Dispatchers.IO) {
                TranscodingSettingsResponse(
                    settings.getBrand(),
                    SettingsService.getTranscodeDirectory().toString(),
                    settings.getDownsamplingCommand().orEmpty(), settings.getHlsCommand().orEmpty(),
                    settings.getVideoImageCommand().orEmpty(),
                    settings.getSubtitlesExtractionCommand().orEmpty(), settings.getTranscodeEstimateTimePadding(),
                    settings.getTranscodeEstimateBytePadding(),
                    service.allTranscodings.sortedBy { it.id }.map { it.toResponse() },
                )
        })
    }
    put("/admin/settings/transcoding") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@put
        }
        val service = context.transcodingService
            ?: return@put call.respondJson(
            ApiError(
                "unavailable",
                "Transcoding settings are not configured"
            ), HttpStatusCode.ServiceUnavailable)
        val settings = context.settingsService
            ?: return@put call.respondJson(ApiError("unavailable", "Settings are not configured"), HttpStatusCode.ServiceUnavailable)
        val request = call.receiveJsonRequest<UpdateTranscodingSettingsRequest>("Expected a JSON transcoding settings object") ?: return@put
        try {
            saveTranscodingSettings(service, settings, request)
            context.recordAdminChange(actor, "settings", "transcoding_updated", "server")
            call.respond(HttpStatusCode.NoContent)
        } catch (failure: IllegalArgumentException) {
            call.respondJson(
                ApiError(
                    "invalid_request",
                    failure.message ?: "Invalid transcoding settings"
                ), HttpStatusCode.BadRequest)
        }
    }
    get("/admin/settings/advanced") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@get
        }
        val settings = context.settingsService
            ?: return@get call.respondJson(ApiError("unavailable", "Settings are not configured"), HttpStatusCode.ServiceUnavailable)
        call.respondJson(AdvancedSettingsResponse(
                settings.getDownloadBitrateLimit(), settings.getUploadBitrateLimit(),
                settings.getSmtpServer().orEmpty(), settings.getSmtpEncryption().orEmpty(), settings.getSmtpPort().orEmpty(),
                settings.getSmtpUser().orEmpty(), settings.getSmtpFrom().orEmpty(), settings.getRecaptchaSiteKey().orEmpty(),
                settings.getBrand(), settings.isCaptchaEnabled(),
        ))
    }
    put("/admin/settings/advanced") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@put
        }
        val settings = context.settingsService
            ?: return@put call.respondJson(ApiError("unavailable", "Settings are not configured"), HttpStatusCode.ServiceUnavailable)
        val request = call.receiveJsonRequest<UpdateAdvancedSettingsRequest>("Expected a JSON advanced settings object") ?: return@put
        try {
            updateAdvancedSettings(settings, request)
            context.recordAdminChange(actor, "settings", "advanced_updated", "server")
            call.respond(HttpStatusCode.NoContent)
        } catch (failure: IllegalArgumentException) {
            call.respondJson(
                ApiError(
                    "invalid_request",
                    failure.message ?: "Invalid advanced settings"
                ), HttpStatusCode.BadRequest)
        }
    }
    get("/admin/settings/music-folders") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@get
        }
        val service = context.musicFolderAdministrationService
            ?: return@get call.respondJson(
            ApiError(
                "unavailable",
                "Library settings are not configured"
            ), HttpStatusCode.ServiceUnavailable)
        call.respondJson(service.settings.toMusicFolderSettingsResponse())
    }
    put("/admin/settings/music-folders") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@put
        }
        val service = context.musicFolderAdministrationService
            ?: return@put call.respondJson(
            ApiError(
                "unavailable",
                "Library settings are not configured"
            ), HttpStatusCode.ServiceUnavailable)
        val request = call.receiveJsonRequest<UpdateMusicFolderSettingsRequest>("Expected a JSON music folder settings object") ?: return@put
        try {
            withContext(Dispatchers.IO) {
                service.save(request.toCommand(service.settings), context.libraryAdministration) { scan ->
                    context.launchLibraryScan(scanScope, actor, scan)
                }
            }
            context.recordAdminChange(actor, "settings", "music_folders_updated", "server")
            call.respond(HttpStatusCode.NoContent)
        } catch (failure: IllegalArgumentException) {
            call.respondJson(ApiError("invalid_request", failure.message ?: "Invalid library settings"), HttpStatusCode.BadRequest)
        }
    }
    post("/admin/settings/music-folders/expunge") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@post call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@post
        }
        val service = context.musicFolderAdministrationService
            ?: return@post call.respondJson(
            ApiError(
                "unavailable",
                "Library settings are not configured"
            ), HttpStatusCode.ServiceUnavailable)
        service.expunge()
        context.recordAdminChange(actor, "settings", "music_folders_expunged", "server")
        call.respond(HttpStatusCode.NoContent)
    }
}
