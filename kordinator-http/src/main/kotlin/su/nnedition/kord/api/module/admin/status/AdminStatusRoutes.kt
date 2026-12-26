package su.nnedition.kord.api.module.admin.status

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.nnedition.kord.health.SimpleStatusAggregator
import su.nnedition.kord.health.Status
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.module.admin.AdminRoutes
import su.nnedition.kord.api.error.respondError
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.support.cacheMetric
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.serialization.toJsonValue
import su.nnedition.kord.api.support.toHealthComponent
import su.nnedition.kord.api.support.toTransferResponse

internal fun AdminRoutes.adminStatusRoutes(
    context: ApiContext,
) {
    get("/health", noStore = true) {
        val contributors = context.monitoring.healthContributors
            ?: return@get call.respondUnavailable("Health contributors are not configured")
        val aggregator = context.monitoring.healthStatusAggregator ?: SimpleStatusAggregator()
        val components = withContext(Dispatchers.IO) {
            contributors.toList().sortedBy { it.name }.map { it.toHealthComponent(aggregator) }
        }
        call.respondJson(AdminHealthResponse(aggregator.getAggregateStatus(components.map { Status(it.status) }.toSet()).code, components))
    }
    get("/path-watchers") {
        val watchers = context.admin.pathWatcher
            ?: return@get call.respondUnavailable("Path watcher service is not configured")
        call.respondJson(watchers.watchers.toSortedMap().map { (name, path) -> PathWatcherResponse(name, path) })
    }
    get("/scheduled-tasks") {
        val tasks = context.admin.scheduler
            ?: return@get call.respondUnavailable("Task scheduler is not configured")
        call.respondJson(tasks.taskInfos.sortedBy { it.name }.map { task ->
                val metadata = task.runMetadata
                ScheduledTaskResponse(
                    task.name, task.created.toString(), task.scheduledBy,
                    metadata?.type?.name, metadata?.firstRun?.toString(), metadata?.lastRun?.toString(), metadata?.nextRun?.toString(),
                )
        })
    }
    get("/cache-statistics") {
        val caches = context.monitoring.cache
            ?: return@get call.respondUnavailable("Cache manager is not configured")
        val meters = context.monitoring.metrics
            ?: return@get call.respondUnavailable("Meter registry is not configured")
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        call.respondJson(caches.cacheNames.sorted().map { name ->
                CacheStatisticsResponse(
                    name,
                    cacheMetric(meters, "cache.gets", name, "result", "hit"),
                    cacheMetric(meters, "cache.gets", name, "result", "miss"),
                    cacheMetric(meters, "cache.puts", name),
                    cacheMetric(meters, "cache.removals", name),
                )
        })
    }
    delete("/cache-statistics/{name}") {
        val caches = context.monitoring.cache
            ?: return@delete call.respondUnavailable("Cache manager is not configured")
        val name = call.parameters["name"]
            ?: return@delete call.respondError("missing_parameter", "Missing cache name", HttpStatusCode.BadRequest)
        val cache = caches.getCache<Any, Any>(name)
            ?: return@delete call.respondError("not_found", "Cache not found", HttpStatusCode.NotFound)
        withContext(Dispatchers.IO) { cache.removeAll() }
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        call.respond(HttpStatusCode.NoContent)
    }
    get("/transfer-statistics") {
        val status = context.monitoring.status
            ?: return@get call.respondUnavailable("Transfer status service is not configured")
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val transfers = withContext(Dispatchers.IO) {
            buildList {
                status.getAllStreamStatuses().filter { it.millisSinceLastUpdate < 3_600_000L }
                .forEach { add(it.toTransferResponse("stream")) }
                status.getAllDownloadStatuses().forEach { add(it.toTransferResponse("download")) }
                status.getAllUploadStatuses().forEach { add(it.toTransferResponse("upload")) }
            }
        }
        call.respondJson(transfers)
    }
    get("/user-transfer-statistics") {
        val statistics = context.accounts.auth?.transferStatistics
            ?: return@get call.respondUnavailable("User statistics service is not configured")
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val users = withContext(Dispatchers.IO) {
            statistics.all().map { user ->
                UserTransferStatisticsResponse(user.username, user.streamed, user.downloaded, user.uploaded)
            }
        }
        call.respondJson(users)
    }
    get("/server-info") {
        val info = context.monitoring.serverInfo
            ?: return@get call.respondUnavailable("Server information service is not configured")
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        call.respondJson(withContext(Dispatchers.IO) { info.snapshot("Kordinator").toJsonValue() })
    }
    get("/server-log") {
        val info = context.monitoring.serverInfo
            ?: return@get call.respondUnavailable("Server information service is not configured")
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        call.respondJson(withContext(Dispatchers.IO) { info.log().toJsonValue() })
    }
    get("/getting-started") {
        val settings = context.admin.settings
            ?: return@get call.respondUnavailable("Settings service is not configured")
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        call.respondJson(mapOf(
                "runningAsRoot" to (System.getProperty("user.name") == "root"),
                "enabled" to settings.isGettingStartedEnabled(),
        ))
    }
    delete("/getting-started") {
        val settings = context.admin.settings
            ?: return@delete call.respondUnavailable("Settings service is not configured")
        withContext(Dispatchers.IO) {
            settings.setGettingStartedEnabled(false)
            settings.save()
        }
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        call.respond(HttpStatusCode.NoContent)
    }
}
