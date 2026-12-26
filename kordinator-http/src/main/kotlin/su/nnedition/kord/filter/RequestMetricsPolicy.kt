package su.nnedition.kord.filter

/** Независимые от фреймворка правила именования и включения запросов в устаревший HTTP-таймер. */
class RequestMetricsPolicy {
    fun metricName(requestUri: String): String = requestUri

    fun shouldMeasure(requestUri: String): Boolean = requestUri.contains(MAIN_PAGE_MARKER)

    private companion object {
        const val MAIN_PAGE_MARKER = "main.view"
    }
}
