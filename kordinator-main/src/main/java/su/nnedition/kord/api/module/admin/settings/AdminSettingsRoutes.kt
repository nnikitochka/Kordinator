package su.nnedition.kord.api.module.admin.settings

import su.nnedition.kord.service.SettingsEnvironment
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
import kotlinx.serialization.json.JsonObject
import su.nnedition.kord.command.GeneralSettingsCommand
import su.nnedition.kord.serialization.KordinatorJson
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.respondForbidden
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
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

// Принимаем старые поля оформления только на входе PUT, не сохраняя их на сервере.
private val RETIRED_PRESENTATION_FIELDS = setOf("themeIndex", "themes", "localeIndex", "locales")

fun Route.adminSettingsRoutes(
    context: ApiContext,
    scanScope: CoroutineScope?,
) {
    get("/admin/settings/general") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondForbidden("Administrator role required")
            return@get
        }
        val service = context.admin.generalSettings
            ?: return@get call.respondUnavailable("General settings are not configured")
        call.respondJson(withContext(Dispatchers.IO) { service.settings })
    }
    put("/admin/settings/general") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondForbidden("Administrator role required")
            return@put
        }
        val service = context.admin.generalSettings
            ?: return@put call.respondUnavailable("General settings are not configured")
        val body = call.receiveJsonRequest<JsonObject>("Expected a JSON general settings object") ?: return@put
        val command = try {
            KordinatorJson.api.decodeFromJsonElement(
                GeneralSettingsCommand.serializer(),
                JsonObject(body.filterKeys { it !in RETIRED_PRESENTATION_FIELDS }),
            )
        } catch (_: IllegalArgumentException) {
            return@put call.respondInvalidRequest("Expected a JSON general settings object")
        }
        try {
            validateGeneralSettings(command)
            withContext(Dispatchers.IO) { service.save(command) }
            context.recordAdminChange(actor, "settings", "general_updated", "server")
            call.respond(HttpStatusCode.NoContent)
        } catch (failure: IllegalArgumentException) {
            call.respondInvalidRequest(failure.message ?: "Invalid general settings")
        }
    }
    get("/admin/settings/transcoding") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondForbidden("Administrator role required")
            return@get
        }
        val service = context.playback.transcoding
            ?: return@get call.respondUnavailable("Transcoding settings are not configured")
        val settings = context.admin.settings
            ?: return@get call.respondUnavailable("Settings are not configured")
        call.respondJson(withContext(Dispatchers.IO) {
                TranscodingSettingsResponse(
                    settings.getBrand(),
                    SettingsEnvironment.getTranscodeDirectory().toString(),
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
            call.respondForbidden("Administrator role required")
            return@put
        }
        val service = context.playback.transcoding
            ?: return@put call.respondUnavailable("Transcoding settings are not configured")
        val settings = context.admin.settings
            ?: return@put call.respondUnavailable("Settings are not configured")
        val request = call.receiveJsonRequest<UpdateTranscodingSettingsRequest>("Expected a JSON transcoding settings object") ?: return@put
        try {
            saveTranscodingSettings(service, settings, request)
            context.recordAdminChange(actor, "settings", "transcoding_updated", "server")
            call.respond(HttpStatusCode.NoContent)
        } catch (failure: IllegalArgumentException) {
            call.respondInvalidRequest(failure.message ?: "Invalid transcoding settings")
        }
    }
    get("/admin/settings/advanced") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondForbidden("Administrator role required")
            return@get
        }
        val settings = context.admin.settings
            ?: return@get call.respondUnavailable("Settings are not configured")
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
            call.respondForbidden("Administrator role required")
            return@put
        }
        val settings = context.admin.settings
            ?: return@put call.respondUnavailable("Settings are not configured")
        val request = call.receiveJsonRequest<UpdateAdvancedSettingsRequest>("Expected a JSON advanced settings object") ?: return@put
        try {
            updateAdvancedSettings(settings, request)
            context.recordAdminChange(actor, "settings", "advanced_updated", "server")
            call.respond(HttpStatusCode.NoContent)
        } catch (failure: IllegalArgumentException) {
            call.respondInvalidRequest(failure.message ?: "Invalid advanced settings")
        }
    }
    get("/admin/settings/music-folders") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondForbidden("Administrator role required")
            return@get
        }
        val service = context.admin.musicFolders
            ?: return@get call.respondUnavailable("Library settings are not configured")
        call.respondJson(service.settings.toMusicFolderSettingsResponse())
    }
    put("/admin/settings/music-folders") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondForbidden("Administrator role required")
            return@put
        }
        val service = context.admin.musicFolders
            ?: return@put call.respondUnavailable("Library settings are not configured")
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
            call.respondInvalidRequest(failure.message ?: "Invalid library settings")
        }
    }
    post("/admin/settings/music-folders/expunge") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@post call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondForbidden("Administrator role required")
            return@post
        }
        val service = context.admin.musicFolders
            ?: return@post call.respondUnavailable("Library settings are not configured")
        service.expunge()
        context.recordAdminChange(actor, "settings", "music_folders_expunged", "server")
        call.respond(HttpStatusCode.NoContent)
    }
}
