package su.nnedition.kord.security.local

import su.nnedition.kord.audit.AuditEvent

internal fun AuditEvent.forAccount(userId: Long, username: String, previous: Pair<String, String>? = null): AuditEvent =
    copy(
        targetType = targetType ?: "user",
        targetId = userId.toString(),
        targetName = username,
        details = if (previous == null) details else details + previous,
    )
