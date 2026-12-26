package su.nnedition.kord.health

/** Составной компонент проверки состояния, содержащий именованные дочерние компоненты. */
interface CompositeHealthContributor : HealthContributor, Iterable<NamedContributor<HealthContributor>> {
    fun getContributor(name: String): HealthContributor?

    companion object {
        @JvmStatic
        fun fromMap(map: Map<String, HealthContributor>): CompositeHealthContributor =
            DefaultCompositeHealthContributor(map)
    }
}
