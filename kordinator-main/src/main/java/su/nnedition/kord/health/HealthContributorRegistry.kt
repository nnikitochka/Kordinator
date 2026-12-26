package su.nnedition.kord.health

/** Реестр именованных компонентов проверки состояния. */
interface HealthContributorRegistry : Iterable<NamedContributor<HealthContributor>> {
    fun registerContributor(name: String, contributor: HealthContributor)
    fun unregisterContributor(name: String): HealthContributor?
    fun getContributor(name: String): HealthContributor?
}
