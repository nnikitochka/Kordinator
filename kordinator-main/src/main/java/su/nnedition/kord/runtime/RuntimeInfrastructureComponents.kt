package su.nnedition.kord.runtime

import su.nnedition.kord.health.HealthContributorRegistry
import su.nnedition.kord.health.HealthIndicator
import su.nnedition.kord.health.StatusAggregator
import su.nnedition.kord.monitor.MetricsManager
import su.nnedition.kord.service.PathWatcherService
import su.nnedition.kord.service.TaskSchedulingService

/** Граница создания инфраструктурных компонентов, принадлежащих одному экземпляру среды выполнения. */
interface RuntimeInfrastructureComponents {
    fun createStatusAggregator(): StatusAggregator

    fun createMeterRegistry(): io.micrometer.core.instrument.MeterRegistry

    fun createMetricsManager(): MetricsManager

    fun createHealthContributorRegistry(
        database: HealthIndicator,
    ): HealthContributorRegistry

    fun createTaskSchedulingService(): TaskSchedulingService

    @Throws(Exception::class)
    fun createPathWatcherService(): PathWatcherService

    fun createCacheManager(): javax.cache.CacheManager
}
