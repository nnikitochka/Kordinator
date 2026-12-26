package su.nnedition.kord.service.lastfm

import su.nnedition.kord.service.SettingsEnvironment
import de.umass.lastfm.Caller

/** Инициализирует общий HTTP-клиент и дисковый кэш Last.fm. */
internal object LastFmClientConfiguration {
    private const val CACHE_TIME_TO_LIVE_MILLIS = 6 * 30 * 24 * 3600 * 1000L

    fun initialize() {
        val caller = Caller.getInstance()
        caller.setUserAgent("Kordinator")
        val cacheDir = SettingsEnvironment.getKordinatorHome().resolve("lastfmcache")
        caller.setCache(LastFmCache(cacheDir, CACHE_TIME_TO_LIVE_MILLIS))
    }
}
