package su.nnedition.kord.health

/** Функциональный интерфейс индикатора, предоставляющего снимок состояния. */
fun interface HealthIndicator : HealthContributor {
    fun health(): Health
}
