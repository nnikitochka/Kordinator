package su.nnedition.kord.api.support

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.audit.AuditResult
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.domain.library.LibraryScan

// Ожидание исполнителя не занимает диспетчер коротких запросов к статусу задания.
private val scanJobsDispatcher = Dispatchers.IO.limitedParallelism(2)

internal fun ApiContext.launchLibraryScan(scanScope: CoroutineScope?, actor: LocalUserPrincipal, scan: LibraryScan) {
    val service = requireNotNull(libraryScanService)
    requireNotNull(scanScope).launch {
        val finalScan = runInterruptible(scanJobsDispatcher) { service.run(scan.id) } ?: return@launch
        recordAdminChange(
            actor,
            "scan",
            finalScan.state.lowercase(),
            "library",
            finalScan.libraryId.toString(),
            details = mapOf(
                "scanId" to finalScan.id,
                "tracksScanned" to finalScan.tracksScanned.toString(),
                "errorCount" to finalScan.errorCount.toString(),
            ),
            operationId = finalScan.id,
            result = when (finalScan.state) {
                "COMPLETED" -> AuditResult.SUCCESS
                "CANCELLED" -> AuditResult.CANCELLED
                else -> AuditResult.FAILURE
            },
        )
    }
}
