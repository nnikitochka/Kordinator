package su.nnedition.kord.service.settings

import com.google.common.util.concurrent.RateLimiter

interface SettingsRateLimitAccess {
    fun getDownloadBitrateLimit(): Long
    fun getDownloadBitrateLimiter(): RateLimiter
    fun setDownloadBitrateLimit(limit: Long)
    fun getUploadBitrateLimit(): Long
    fun getUploadBitrateLimiter(): RateLimiter
    fun setUploadBitrateLimit(limit: Long)
}
