package su.nnedition.kord.runtime

import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.audit.AuditEventRecorder
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.media.MediaScannerService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.search.AnalyzerFactory
import su.nnedition.kord.service.search.DocumentFactory
import su.nnedition.kord.service.search.IndexManager
import su.nnedition.kord.service.search.QueryFactory
import su.nnedition.kord.service.search.SearchServiceImpl
import su.nnedition.kord.service.search.SearchServiceUtilities

/** Граница создания поисковых компонентов, принадлежащих одному экземпляру среды выполнения. */
interface RuntimeSearchComponents {
    fun createMediaScannerService(
        settingsService: SettingsService,
        indexManager: IndexManager,
        mediaFileService: MediaFileService,
        mediaFolderService: MediaFolderService,
        coverArtService: CoverArtService,
    ): MediaScannerService

    fun createMediaScannerServiceWithAuditRecorder(
        settingsService: SettingsService,
        indexManager: IndexManager,
        mediaFileService: MediaFileService,
        mediaFolderService: MediaFolderService,
        coverArtService: CoverArtService,
        auditEventRecorder: AuditEventRecorder?,
    ): MediaScannerService

    fun createAnalyzerFactory(): AnalyzerFactory

    fun createDocumentFactory(): DocumentFactory

    fun createIndexManager(): IndexManager

    fun createQueryFactory(): QueryFactory

    fun createSearchServiceUtilities(
        mediaFileService: MediaFileService,
    ): SearchServiceUtilities

    fun createSearchService(
        mediaFileService: MediaFileService,
    ): SearchServiceImpl
}
