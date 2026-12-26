package su.nnedition.kord.domain

/**
 * Результат поиска.
 */
class ParamSearchResult<T> {
    val items: MutableList<T> = ArrayList()

    var offset: Int = 0
    var totalHits: Int = 0
}
