package su.nnedition.kord.runtime

import su.nnedition.kord.health.HealthContributorRegistry
import su.nnedition.kord.health.HealthIndicator
import su.nnedition.kord.health.StatusAggregator
import su.nnedition.kord.monitor.MetricsManager
import su.nnedition.kord.service.PathWatcherService
import su.nnedition.kord.service.TaskSchedulingService

/** Лениво собирает инфраструктурные компоненты под общей блокировкой среды выполнения. */
internal class RuntimeInfrastructureComposition(private val context: RuntimeCompositionContext) : RuntimeInfrastructureComponents {
    private var cacheManager: javax.cache.CacheManager? = null
    private var taskSchedulingService: TaskSchedulingService? = null
    private var pathWatcherService: PathWatcherService? = null
    private var healthContributorRegistry: HealthContributorRegistry? = null
    private var metricsManager: MetricsManager? = null
    private var meterRegistry: io.micrometer.core.instrument.MeterRegistry? = null
    private var statusAggregator: StatusAggregator? = null

    override fun createStatusAggregator(): StatusAggregator = synchronized(context.lock) {
        if (statusAggregator == null) {
            statusAggregator = RuntimeHealthFactory.createStatusAggregator(context.configuration)
        }
        return@synchronized statusAggregator!!
    }

    override fun createMeterRegistry(): io.micrometer.core.instrument.MeterRegistry = synchronized(context.lock) {
        if (meterRegistry == null) {
            meterRegistry = RuntimeHealthFactory.createMeterRegistry()
        }
        return@synchronized meterRegistry!!
    }

    override fun createMetricsManager(): MetricsManager = synchronized(context.lock) {
        if (metricsManager == null) {
            metricsManager = RuntimeHealthFactory.createMetricsManager(context.configuration)
            context.lifecycleRegistry.registerShutdown("metricsManager", metricsManager)
        }
        return@synchronized metricsManager!!
    }

    override fun createHealthContributorRegistry(
        database: HealthIndicator,
    ): HealthContributorRegistry = synchronized(context.lock) {
        if (healthContributorRegistry == null) {
            healthContributorRegistry = RuntimeHealthFactory.createHealthContributorRegistry(database, context.configuration.kordinatorHome)
        }
        return@synchronized healthContributorRegistry!!
    }

    override fun createTaskSchedulingService(): TaskSchedulingService = synchronized(context.lock) {
        if (taskSchedulingService == null) {
            taskSchedulingService = TaskSchedulingService()
            context.lifecycleRegistry.registerShutdown("taskSchedulingService", taskSchedulingService)
        }
        return@synchronized taskSchedulingService!!
    }

    @Throws(Exception::class)
    override fun createPathWatcherService(): PathWatcherService = synchronized(context.lock) {
        if (pathWatcherService == null) {
            pathWatcherService = PathWatcherService()
            context.lifecycleRegistry.registerShutdown("pathWatcherService", pathWatcherService)
        }
        return@synchronized pathWatcherService!!
    }

    override fun createCacheManager(): javax.cache.CacheManager = synchronized(context.lock) {
        if (cacheManager == null) {
            cacheManager = CacheFactory().createCacheManager()
            context.lifecycleRegistry.registerShutdown("cacheManager", { cacheManager!!.close() })
        }
        return@synchronized cacheManager!!
    }
}
