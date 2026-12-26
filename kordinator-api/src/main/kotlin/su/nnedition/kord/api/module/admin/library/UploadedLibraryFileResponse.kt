package su.nnedition.kord.api.module.admin.library

import kotlinx.serialization.Serializable

@Serializable
data class UploadedLibraryFileResponse(val libraryId: Long, val path: String, val sizeBytes: Long)
