package su.nnedition.kord.domain.library

import java.nio.file.Path

data class CatalogTrackFile(
    val path: Path,
    val sizeBytes: Long,
    val contentType: String,
)
