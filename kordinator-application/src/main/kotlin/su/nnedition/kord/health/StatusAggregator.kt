package su.nnedition.kord.health

/** Объединяет несколько статусов состояния в один итоговый статус. */
interface StatusAggregator {
    fun getAggregateStatus(statuses: Set<Status>?): Status
}
