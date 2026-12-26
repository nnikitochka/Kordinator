package su.nnedition.kord.runtime

import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.audit.AuditEventRecorder
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.media.MediaScannerService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.TaskSchedulingService
import su.nnedition.kord.service.search.IndexManager
import su.nnedition.kord.repository.media.AlbumRepository
import su.nnedition.kord.repository.media.ArtistRepository
import su.nnedition.kord.repository.media.MediaFileRepository

/** Создаёт сканер медиабиблиотеки из его явных зависимостей среды выполнения. */
object RuntimeScannerFactory {
    @JvmStatic
    fun createMediaScannerService(
        settingsService: SettingsService,
        indexManager: IndexManager,
        mediaFileService: MediaFileService,
        mediaFolderService: MediaFolderService,
        coverArtService: CoverArtService,
        mediaFileDao: MediaFileRepository,
        artistDao: ArtistRepository,
        albumDao: AlbumRepository,
        taskSchedulingService: TaskSchedulingService,
        scannerParallelism: Int,
        auditEventRecorder: AuditEventRecorder? = null,
    ) = MediaScannerService(
        settingsService, indexManager, mediaFileService, mediaFolderService,
        coverArtService, mediaFileDao, artistDao, albumDao, taskSchedulingService, scannerParallelism, auditEventRecorder,
    )
}
