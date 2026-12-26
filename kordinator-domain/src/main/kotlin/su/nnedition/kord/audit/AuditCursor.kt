package su.nnedition.kord.audit

import java.time.Instant
import java.util.Base64

data class AuditCursor(val occurredAt: Instant, val id: Long) {
    fun encode(): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString("$occurredAt|$id".toByteArray(Charsets.UTF_8))

    companion object {
        fun decode(value: String?): AuditCursor? {
            if (value.isNullOrBlank()) return null
            return runCatching {
                val (time, id) = Base64.getUrlDecoder().decode(value).toString(Charsets.UTF_8).split('|', limit = 2)
                AuditCursor(Instant.parse(time), id.toLong())
            }.getOrNull()
        }
    }
}
