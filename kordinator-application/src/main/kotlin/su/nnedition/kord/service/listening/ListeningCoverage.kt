package su.nnedition.kord.service.listening

/** Измеряет время, прослушанное хотя бы один раз, с учётом повторов и отдельно по каждому слою воспроизведения. */
internal class ListeningCoverage(private val durationMs: Long?) {
    private val boundaries = sortedMapOf<Long, Int>()

    fun add(startMs: Long, endMs: Long) {
        val maximum = durationMs ?: Long.MAX_VALUE
        val start = startMs.coerceIn(0, maximum)
        val end = endMs.coerceIn(0, maximum)
        if (end <= start) return
        boundaries[start] = (boundaries[start] ?: 0) + 1
        boundaries[end] = (boundaries[end] ?: 0) - 1
    }

    private inline fun visitSpans(visit: (length: Long, depth: Int) -> Unit) {
        var depth = 0
        var previous = 0L
        for ((position, change) in boundaries) {
            if (depth > 0) visit(position - previous, depth)
            depth += change
            previous = position
        }
    }

    fun totals(): Totals {
        var unique = 0L
        var total = 0L
        visitSpans { length, depth ->
            unique += length
            total += length * depth
        }
        return Totals(unique, total)
    }

    /** Для учёта каждого слоя требуется не менее 80% подтверждённой длительности трека. */
    fun completedListens(): Long {
        val duration = durationMs ?: return 0
        val layerCoverage = mutableListOf<Long>()
        visitSpans { length, depth ->
            while (layerCoverage.size < depth) layerCoverage += 0L
            for (layer in 0 until depth) layerCoverage[layer] += length
        }
        val minimumCoverage = (duration * 4 + 4) / 5
        return layerCoverage.count { it >= minimumCoverage }.toLong()
    }

    data class Totals(val uniqueMs: Long, val totalMs: Long)
}
