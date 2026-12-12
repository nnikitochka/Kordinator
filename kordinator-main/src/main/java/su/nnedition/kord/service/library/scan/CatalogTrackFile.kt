package su.nnedition.kord.service.library.scan

import java.nio.file.Path

data class CatalogTrackFile(
    val path: Path,
    val sizeBytes: Long,
    val contentType: String,
)