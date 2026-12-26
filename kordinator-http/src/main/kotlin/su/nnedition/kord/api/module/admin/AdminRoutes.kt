package su.nnedition.kord.api.module.admin

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.route
import kotlinx.coroutines.CoroutineScope
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.respondForbidden
import su.nnedition.kord.api.module.admin.audit.adminEventJournalRoutes
import su.nnedition.kord.api.module.admin.database.databaseRoutes
import su.nnedition.kord.api.module.admin.library.adminLibraryRoutes
import su.nnedition.kord.api.module.admin.library.libraryScanRoutes
import su.nnedition.kord.api.module.admin.player.adminPlayerRoutes
import su.nnedition.kord.api.module.admin.settings.adminSettingsRoutes
import su.nnedition.kord.api.module.admin.status.adminStatusRoutes
import su.nnedition.kord.api.module.admin.user.adminUserLibrariesRoutes
import su.nnedition.kord.api.module.admin.user.adminUserManagementRoutes
import su.nnedition.kord.api.module.admin.user.adminUserRoutes
import su.nnedition.kord.security.LocalUserPrincipal

/** Обработчик получает администратора только после проверки роли в текущей сессии. */
internal class AdminRoutes(
    private val parent: Route,
    private val forbiddenMessage: String = "Administrator role required",
) {
    fun get(path: String, noStore: Boolean = false, handler: suspend RoutingContext.(LocalUserPrincipal) -> Unit) =
        register(path, HttpMethod.Get, noStore, handler)

    fun put(path: String, noStore: Boolean = false, handler: suspend RoutingContext.(LocalUserPrincipal) -> Unit) =
        register(path, HttpMethod.Put, noStore, handler)

    fun post(path: String, noStore: Boolean = false, handler: suspend RoutingContext.(LocalUserPrincipal) -> Unit) =
        register(path, HttpMethod.Post, noStore, handler)

    fun delete(path: String, handler: suspend RoutingContext.(LocalUserPrincipal) -> Unit) =
        register(path, HttpMethod.Delete, false, handler)

    private fun register(
        path: String,
        method: HttpMethod,
        noStore: Boolean,
        handler: suspend RoutingContext.(LocalUserPrincipal) -> Unit,
    ) {
        parent.route(path, method) {
            handle {
                if (noStore) call.response.headers.append(HttpHeaders.CacheControl, "no-store")
                val actor = call.principal<LocalUserPrincipal>() ?: return@handle call.respond(HttpStatusCode.Unauthorized)
                if (!actor.isAdmin) return@handle call.respondForbidden(forbiddenMessage)
                handler(actor)
            }
        }
    }
}

internal fun Route.adminRoutes(api: ApiContext, scanScope: CoroutineScope?) {
    route("/admin") {
        with(AdminRoutes(this)) {
            adminStatusRoutes(api)
            adminEventJournalRoutes(api)
            adminSettingsRoutes(api, scanScope)
            adminPlayerRoutes(api)
            databaseRoutes(api)
            adminUserRoutes(api)
            adminUserManagementRoutes(api)
            adminUserLibrariesRoutes(api)
            adminLibraryRoutes(api, scanScope)
            libraryScanRoutes(api, scanScope)
        }
    }
}
