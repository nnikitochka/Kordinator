package su.nnedition.kord.api.module.auth

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.UnsupportedMediaTypeException
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.ApiError
import su.nnedition.kord.api.authDispatcher
import su.nnedition.kord.api.support.MAX_PASSWORD_LENGTH
import su.nnedition.kord.api.support.respondJson

private suspend inline fun <reified T : Any> ApplicationCall.receiveAuthRequest(errorMessage: String): T? = try {
    receive<T>()
} catch (failure: BadRequestException) {
    failure.cancellationCause()?.let { throw it }
    respondJson(ApiError("invalid_request", errorMessage), HttpStatusCode.BadRequest)
    null
} catch (_: ContentTransformationException) {
    respondJson(ApiError("invalid_request", errorMessage), HttpStatusCode.BadRequest)
    null
} catch (_: UnsupportedMediaTypeException) {
    respondJson(ApiError("invalid_request", errorMessage), HttpStatusCode.BadRequest)
    null
}

private fun Throwable.cancellationCause(): CancellationException? {
    var cause: Throwable? = this
    while (cause != null) {
        if (cause is CancellationException) return cause
        cause = cause.cause
    }
    return null
}

fun Route.authRoutes(
    context: ApiContext
) {
    val authService = requireNotNull(context.authService)
    get("/auth/setup") {
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val required = withContext(authDispatcher) { authService.requiresInitialAdmin() }
        call.respondJson(mapOf("setupRequired" to required))
    }
    post("/auth/setup") {
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val request = call.receiveAuthRequest<LoginRequest>("Expected username and password") ?: return@post
        try {
            withContext(authDispatcher) { authService.createInitialAdmin(request.username, request.password) }
            call.respond(HttpStatusCode.Created)
        } catch (_: IllegalArgumentException) {
            call.respondJson(
                ApiError("invalid_account", "Username must be 3–64 letters, digits, dots, underscores or hyphens; password must be 12–1024 characters"),
                HttpStatusCode.BadRequest,
            )
        } catch (failure: IllegalStateException) {
            if (failure.message !in setOf(
                    "Initial administrator has already been created",
                    "Initial administrator can only be created before any user account",
                    "Initial administrator setup conflicted with another request",
                )
            ) throw failure
            call.respondJson(ApiError("setup_complete", "An administrator has already been created"), HttpStatusCode.Conflict)
        }
    }
    post("/auth/login") {
        val request = call.receiveAuthRequest<LoginRequest>("Expected username and password") ?: return@post
        if (request.username.length > 64 || request.password.length > MAX_PASSWORD_LENGTH) {
            call.respondJson(ApiError("invalid_request", "Username or password is too long"), HttpStatusCode.BadRequest)
            return@post
        }
        val source = call.request.local.remoteHost
        if (context.loginRateLimiter.isLimited(source)) {
            call.respondJson(ApiError("login_rate_limited", "Too many attempts; try again later"), HttpStatusCode.TooManyRequests)
            return@post
        }
        val session = withContext(authDispatcher) { authService.login(request.username, request.password) }
        if (session == null) {
            context.loginRateLimiter.recordFailure(source)
            call.respondJson(ApiError("invalid_credentials", "Invalid username or password"), HttpStatusCode.Unauthorized)
        } else {
            context.loginRateLimiter.clear(source)
            call.respondJson(LoginResponse(session.token, expiresAt = session.expiresAt.toString()))
        }
    }
    post("/auth/password-recovery") {
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val request = call.receiveAuthRequest<PasswordRecoveryRequest>("Expected an email address") ?: return@post
        val source = call.request.local.remoteHost
        if (!context.recoveryRateLimiter.isLimited(source)) {
            context.recoveryRateLimiter.recordFailure(source)
            withContext(Dispatchers.IO) { context.passwordRecoveryService?.request(request.email) }
        }
        call.respondJson(PasswordRecoveryAcceptedResponse(), HttpStatusCode.Accepted)
    }
    post("/auth/password-recovery/reset") {
        val service = context.passwordRecoveryService
        if (service == null) {
            call.respondJson(ApiError("unavailable", "Password recovery is not configured"), HttpStatusCode.ServiceUnavailable)
            return@post
        }
        val request = call.receiveAuthRequest<CompletePasswordRecoveryRequest>("Expected a recovery token and new password") ?: return@post
        val changed = try {
            withContext(authDispatcher) { service.reset(request.token, request.newPassword) }
        } catch (_: IllegalArgumentException) {
            call.respondJson(ApiError("invalid_password", "Password must contain 12 to 1024 characters"), HttpStatusCode.BadRequest)
            return@post
        }
        if (changed) call.respond(HttpStatusCode.NoContent) else {
            call.respondJson(ApiError("invalid_recovery_token", "Recovery token is invalid or expired"), HttpStatusCode.BadRequest)
        }
    }
}
