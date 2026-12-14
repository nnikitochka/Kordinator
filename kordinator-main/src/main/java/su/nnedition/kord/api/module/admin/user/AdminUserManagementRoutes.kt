package su.nnedition.kord.api.module.admin.user

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.put
import kotlinx.coroutines.withContext
import su.nnedition.kord.security.LastEnabledAdministratorException
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.authDispatcher
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.recordAdminChange
import su.nnedition.kord.api.support.adminAuditEvent

fun Route.adminUserManagementRoutes(
    context: ApiContext,
) {
    val authService = requireNotNull(context.authService)
    put("/admin/users/{id}") {
        val actor = call.principal<LocalUserPrincipal>()
            ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@put
        }
        val targetId = call.parameters["id"]?.toLongOrNull()
        if (targetId == null || targetId < 0) {
            call.respondJson(ApiError("invalid_request", "User ID must be a non-negative number"), HttpStatusCode.BadRequest)
            return@put
        }
        val request = call.receiveJsonRequest<RenameUserRequest>("Expected username") ?: return@put
        try {
            val previousName = withContext(authDispatcher) { authService.users().firstOrNull { it.id == targetId }?.username }
            val renamed = withContext(authDispatcher) { authService.renameUser(targetId, request.username) }
            if (renamed) {
                if (previousName != null && previousName != request.username) context.recordAdminChange(actor, "user", "renamed", "user", targetId.toString(), request.username)
                call.respond(HttpStatusCode.NoContent)
            } else {
                call.respondJson(ApiError("user_not_found", "User does not exist"), HttpStatusCode.NotFound)
            }
        } catch (_: IllegalArgumentException) {
            call.respondJson(
                ApiError(
                    "invalid_username",
                    "Username must contain 3 to 64 letters, digits, dots, underscores or hyphens"
                ), HttpStatusCode.BadRequest)
        } catch (failure: java.sql.SQLException) {
            if (failure.sqlState?.startsWith("23") == true) {
                call.respondJson(
                    ApiError(
                        "username_exists",
                        "An account with that username already exists"
                    ), HttpStatusCode.Conflict)
            } else {
                throw failure
            }
        }
    }
    delete("/admin/users/{id}") {
        val actor = call.principal<LocalUserPrincipal>()
            ?: return@delete call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@delete
        }
        val targetId = call.parameters["id"]?.toLongOrNull()
        if (targetId == null || targetId < 0) {
            call.respondJson(ApiError("invalid_request", "User ID must be a non-negative number"), HttpStatusCode.BadRequest)
            return@delete
        }
        if (targetId == actor.id) {
            call.respondJson(
                ApiError(
                    "invalid_operation",
                    "Cannot delete the current administrator account"
                ), HttpStatusCode.Conflict)
            return@delete
        }
        try {
            val deleted = withContext(authDispatcher) { authService.deleteUser(targetId, context.adminAuditEvent(actor, "user", "deleted", "user", targetId.toString())) }
            if (deleted) {
                call.respond(HttpStatusCode.NoContent)
            } else {
                call.respondJson(ApiError("user_not_found", "User does not exist"), HttpStatusCode.NotFound)
            }
        } catch (_: LastEnabledAdministratorException) {
            call.respondJson(
                ApiError(
                    "last_administrator",
                    "At least one enabled administrator must remain"
                ), HttpStatusCode.Conflict)
        }
    }
    put("/admin/users/{id}/role") {
        val actor = call.principal<LocalUserPrincipal>()
            ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@put
        }
        val targetId = call.parameters["id"]?.toLongOrNull()
        if (targetId == null) {
            call.respondJson(ApiError("invalid_request", "User ID must be a number"), HttpStatusCode.BadRequest)
            return@put
        }
        if (targetId == actor.id) {
            call.respondJson(
                ApiError(
                    "invalid_operation",
                    "Cannot change the current administrator role"
                ), HttpStatusCode.Conflict)
            return@put
        }
        val request = call.receiveJsonRequest<SetUserRoleRequest>("Expected role") ?: return@put
        try {
            val updated = withContext(authDispatcher) { authService.setUserRole(targetId, request.role, context.adminAuditEvent(actor, "user", "role_changed", "user", targetId.toString(), details = mapOf("role" to request.role))) }
            if (updated) {
                call.respond(HttpStatusCode.NoContent)
            } else {
                call.respondJson(ApiError("user_not_found", "User does not exist"), HttpStatusCode.NotFound)
            }
        } catch (_: IllegalArgumentException) {
            call.respondJson(ApiError("invalid_role", "Role must be USER or ADMIN"), HttpStatusCode.BadRequest)
        } catch (_: LastEnabledAdministratorException) {
            call.respondJson(
                ApiError(
                    "last_administrator",
                    "At least one enabled administrator must remain"
                ), HttpStatusCode.Conflict)
        }
    }
    put("/admin/users/{id}/enabled") {
        val actor = call.principal<LocalUserPrincipal>()
            ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@put
        }
        val targetId = call.parameters["id"]?.toLongOrNull()
        if (targetId == null) {
            call.respondJson(ApiError("invalid_request", "User ID must be a number"), HttpStatusCode.BadRequest)
            return@put
        }
        if (targetId == actor.id) {
            call.respondJson(
                ApiError(
                    "invalid_operation",
                    "Cannot disable the current administrator account"
                ), HttpStatusCode.Conflict)
            return@put
        }
        val request = call.receiveJsonRequest<SetUserEnabledRequest>("Expected enabled") ?: return@put
        val changed = withContext(authDispatcher) { authService.setUserEnabled(targetId, request.enabled, context.adminAuditEvent(actor, "user", "enabled_changed", "user", targetId.toString(), details = mapOf("enabled" to request.enabled.toString()))) }
        if (changed) {
            call.respond(HttpStatusCode.NoContent)
        } else {
            call.respondJson(ApiError("user_not_found", "User does not exist"), HttpStatusCode.NotFound)
        }
    }
    put("/admin/users/{id}/password") {
        val actor = call.principal<LocalUserPrincipal>()
            ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@put
        }
        val targetId = call.parameters["id"]?.toLongOrNull()
        if (targetId == null || targetId < 0) {
            call.respondJson(ApiError("invalid_request", "User ID must be a non-negative number"), HttpStatusCode.BadRequest)
            return@put
        }
        val request = call.receiveJsonRequest<ResetUserPasswordRequest>("Expected password") ?: return@put
        try {
            val reset = withContext(authDispatcher) { authService.resetPassword(targetId, request.password, context.adminAuditEvent(actor, "user", "password_reset", "user", targetId.toString())) }
            if (reset) {
                call.respond(HttpStatusCode.NoContent)
            } else {
                call.respondJson(ApiError("user_not_found", "User does not exist"), HttpStatusCode.NotFound)
            }
        } catch (_: IllegalArgumentException) {
            call.respondJson(
                ApiError(
                    "invalid_password",
                    "Password must contain 12 to 1024 characters"
                ), HttpStatusCode.BadRequest)
        }
    }
    put("/admin/users/{id}/email") {
        val actor = call.principal<LocalUserPrincipal>()
            ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@put
        }
        val targetId = call.parameters["id"]?.toLongOrNull()
        if (targetId == null || targetId < 0) {
            call.respondJson(ApiError("invalid_request", "User ID must be a non-negative number"), HttpStatusCode.BadRequest)
            return@put
        }
        val request = call.receiveJsonRequest<SetUserEmailRequest>("Expected email or null") ?: return@put
        try {
            val previousEmail = withContext(authDispatcher) { authService.users().firstOrNull { it.id == targetId }?.email }
            val normalizedEmail = request.email?.trim()?.lowercase()
            val updated = withContext(authDispatcher) { authService.setUserEmail(targetId, request.email) }
            if (updated) {
                if (previousEmail != normalizedEmail) context.recordAdminChange(actor, "user", "email_changed", "user", targetId.toString())
                call.respond(HttpStatusCode.NoContent)
            } else {
                call.respondJson(ApiError("user_not_found", "User does not exist"), HttpStatusCode.NotFound)
            }
        } catch (_: IllegalArgumentException) {
            call.respondJson(ApiError("invalid_email", "Email address is invalid"), HttpStatusCode.BadRequest)
        } catch (failure: java.sql.SQLException) {
            if (failure.sqlState?.startsWith("23") == true) {
                call.respondJson(ApiError("email_exists", "An account already uses that email address"), HttpStatusCode.Conflict)
            } else {
                throw failure
            }
        }
    }
}
