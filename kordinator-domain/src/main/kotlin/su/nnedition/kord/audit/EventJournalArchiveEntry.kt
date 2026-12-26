package su.nnedition.kord.audit

import java.time.Instant

data class EventJournalArchiveEntry(val path: String, val from: Instant, val to: Instant)
