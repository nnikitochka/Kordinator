package su.nnedition.kord.ktor

import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaScannerService

internal data class CoreCatalogFixture(
    val mediaFileService: MediaFileService,
    val mediaScannerService: MediaScannerService,
)
