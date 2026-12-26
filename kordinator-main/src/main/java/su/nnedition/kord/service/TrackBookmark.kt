package su.nnedition.kord.service

import java.time.Instant
import su.nnedition.kord.domain.catalog.CatalogTrack

data class TrackBookmark(
    val track: CatalogTrack,
    val positionMillis: Long,
    val comment: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)
