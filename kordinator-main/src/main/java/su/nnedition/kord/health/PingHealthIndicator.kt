package su.nnedition.kord.health

/** Индикатор состояния для базовой проверки доступности. */
class PingHealthIndicator : HealthIndicator {
    override fun health(): Health = Health.up().build()
}
