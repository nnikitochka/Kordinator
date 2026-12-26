package su.nnedition.kord.api.services

import su.nnedition.kord.service.TagEditService
import su.nnedition.kord.service.issue.MetadataIssueService
import su.nnedition.kord.service.library.LibraryCatalogService
import su.nnedition.kord.service.library.scan.LibraryScanService
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService

class LibraryServices(
    val folders: MediaFolderService? = null,
    val files: MediaFileService? = null,
    val scans: LibraryScanService? = null,
    val catalog: LibraryCatalogService? = null,
    val metadataIssues: MetadataIssueService? = null,
    val tags: TagEditService? = null,
)
