package su.nnedition.kord.audit

data class AuditEventPage(
    val events: List<AuditEventRecord>,
    val nextCursor: String?,
    val unavailableArchives: List<UnavailableArchiveRange> = emptyList(),
) {
    companion object {
        internal fun fromOrdered(
            rows: List<AuditEventRecord>,
            limit: Int,
            unavailable: List<UnavailableArchiveRange> = emptyList(),
        ): AuditEventPage {
            val page = rows.take(limit)
            val cursor = if (rows.size > limit) {
                val last = page.last()
                AuditCursor(last.event.occurredAt, last.id).encode()
            } else null
            return AuditEventPage(page, cursor, unavailable)
        }
    }
}
