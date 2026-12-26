package su.nnedition.kord.api.module.admin.user

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import kotlinx.coroutines.withContext
import su.nnedition.kord.domain.user.AccountConflictException
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.module.admin.AdminRoutes
import su.nnedition.kord.api.error.respondError
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.authDispatcher
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.recordAdminChange

internal fun AdminRoutes.adminUserRoutes(
    context: ApiContext,
) {
    val authService = requireNotNull(context.accounts.auth)
    get("/users") {
        val users = withContext(authDispatcher) {
            authService.users().map { AdminUserResponse(it.id, it.username, it.role, it.enabled, it.email) }
        }
        call.respondJson(users)
    }
    get("/users/{id}") {
        val targetId = call.parameters["id"]?.toLongOrNull()
        if (targetId == null || targetId < 0) {
            call.respondInvalidRequest("User ID must be a non-negative number")
            return@get
        }
        val user = withContext(authDispatcher) { authService.users().firstOrNull { it.id == targetId } }
        val libraries = withContext(authDispatcher) { authService.allowedLibraries(targetId) }
        if (user == null || libraries == null) call.respond(HttpStatusCode.NotFound)
        else call.respondJson(AdminUserDetailsResponse(
                AdminUserResponse(user.id, user.username, user.role, user.enabled, user.email),
                libraries.sorted(),
        ))
    }
    post("/users") { actor ->
        val request = call.receiveJsonRequest<CreateUserRequest>("Expected username, password and optional role") ?: return@post
        try {
            val id = withContext(authDispatcher) {
                authService.createUser(request.username, request.password, request.role, request.email)
            }
            context.recordAdminChange(actor, "user", "created", "user", id.toString(), request.username, "Created user account", mapOf("role" to request.role))
            call.respondJson(
                AdminUserResponse(id, request.username, request.role, true, request.email?.trim()?.lowercase()),
                HttpStatusCode.Created,
            )
        } catch (_: IllegalArgumentException) {
            call.respondError("invalid_account", "Username, password or role is invalid", HttpStatusCode.BadRequest)
        } catch (_: AccountConflictException) {
            call.respondError(
                "account_exists",
                "That username or email address is already in use",
                HttpStatusCode.Conflict,
            )
        }
    }
}
