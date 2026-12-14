package su.nnedition.kord.audit

data class AuditEventPage(
    val events: List<AuditEventRecord>,
    val nextCursor: String?,
    val unavailableArchives: List<UnavailableArchiveRange> = emptyList(),
)
