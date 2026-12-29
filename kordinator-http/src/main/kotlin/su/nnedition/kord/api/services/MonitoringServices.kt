package su.nnedition.kord.api.services

import io.micrometer.core.instrument.MeterRegistry
import javax.cache.CacheManager
import su.nnedition.kord.health.HealthContributorRegistry
import su.nnedition.kord.health.StatusAggregator
import su.nnedition.kord.service.ServerInfoService
import su.nnedition.kord.service.transfer.TransferMonitor

class MonitoringServices(
    val healthContributors: HealthContributorRegistry? = null,
    val healthStatusAggregator: StatusAggregator? = null,
    val cache: CacheManager? = null,
    val metrics: MeterRegistry? = null,
    val transfers: TransferMonitor = TransferMonitor(),
    val serverInfo: ServerInfoService? = null,
)
