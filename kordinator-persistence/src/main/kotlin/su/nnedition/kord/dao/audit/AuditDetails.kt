package su.nnedition.kord.dao.audit

import su.nnedition.kord.serialization.KordinatorJson

private const val MAX_DETAILS_JSON_CHARS = 3800

internal fun encodeDetails(details: Map<String, String>): String {
    val safe = linkedMapOf<String, String>()
    val redacted = details.filterKeys { key ->
        val normalized = key.lowercase().replace("-", "_")
        listOf("password", "passwd", "token", "secret", "authorization", "cookie", "credential", "api_key", "apikey").none(normalized::contains)
    }
    var omitted = redacted.size != details.size
    for ((rawKey, rawValue) in redacted.entries.take(64)) {
        val key = rawKey.take(128)
        val value = rawValue.take(512)
        if (key != rawKey || value != rawValue) omitted = true
        safe[key] = value
        if (KordinatorJson.storage.encodeToString(safe).length > MAX_DETAILS_JSON_CHARS) {
            safe.remove(key)
            omitted = true
            break
        }
    }
    if (redacted.size > 64) omitted = true
    if (omitted) safe["_truncated_or_redacted"] = "true"
    return KordinatorJson.storage.encodeToString(safe)
}
