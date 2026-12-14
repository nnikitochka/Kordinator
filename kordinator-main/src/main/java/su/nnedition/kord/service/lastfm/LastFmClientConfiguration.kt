package su.nnedition.kord.service.lastfm

import de.umass.lastfm.Caller
import su.nnedition.kord.service.SettingsService

/** Initializes Last.fm's shared HTTP client and disk cache. */
internal object LastFmClientConfiguration {
    private const val CACHE_TIME_TO_LIVE_MILLIS = 6 * 30 * 24 * 3600 * 1000L

    fun initialize() {
        val caller = Caller.getInstance()
        caller.setUserAgent("Kordinator")
        val cacheDir = SettingsService.getKordinatorHome().resolve("lastfmcache")
        caller.setCache(LastFmCache(cacheDir, CACHE_TIME_TO_LIVE_MILLIS))
    }
}
