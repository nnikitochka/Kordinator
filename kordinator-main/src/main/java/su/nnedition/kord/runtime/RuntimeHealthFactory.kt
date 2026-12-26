package su.nnedition.kord.runtime

import java.nio.file.Path
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import su.nnedition.kord.health.DefaultHealthContributorRegistry
import su.nnedition.kord.health.DiskSpaceHealthIndicator
import su.nnedition.kord.health.HealthContributorRegistry
import su.nnedition.kord.health.HealthIndicator
import su.nnedition.kord.health.PingHealthIndicator
import su.nnedition.kord.health.SimpleStatusAggregator
import su.nnedition.kord.health.StatusAggregator
import su.nnedition.kord.monitor.MetricsManager

/** Создаёт инфраструктуру проверки состояния, метрик и статуса сервера. */
object RuntimeHealthFactory {
    @JvmStatic
    fun createMetricsManager(configuration: RuntimeConfiguration) = MetricsManager(configuration)

    @JvmStatic
    fun createHealthContributorRegistry(database: HealthIndicator, home: Path): HealthContributorRegistry =
        DefaultHealthContributorRegistry().apply {
            registerContributor("db", database)
            registerContributor("diskSpace", DiskSpaceHealthIndicator(home))
            registerContributor("ping", PingHealthIndicator())
        }

    @JvmStatic
    fun createStatusAggregator(configuration: RuntimeConfiguration): StatusAggregator =
        SimpleStatusAggregator(configuration.getHealthStatusOrder())

    @JvmStatic
    fun createMeterRegistry(): MeterRegistry = SimpleMeterRegistry()
}
