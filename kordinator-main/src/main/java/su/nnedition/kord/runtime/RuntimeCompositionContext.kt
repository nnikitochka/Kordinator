package su.nnedition.kord.runtime

/** Общие для всех групп композиции владение, состояние графа и реентерабельная блокировка. */
internal class RuntimeCompositionContext(
    val configuration: RuntimeConfiguration,
    val lifecycleRegistry: LifecycleRegistry,
) {
    val lock = Any()
    lateinit var root: RuntimeCompositionRoot
    val persistence = RuntimePersistenceComposition(this)
    val infrastructure = RuntimeInfrastructureComposition(this)
    val search = RuntimeSearchComposition(this)
    val settings = RuntimeSettingsComposition(this)
    val media = RuntimeMediaComposition(this)
    val playlist = RuntimePlaylistComposition(this)
    val playback = RuntimePlaybackComposition(this)
    val application = RuntimeApplicationComposition(this)
}
