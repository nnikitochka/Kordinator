package su.nnedition.kord.domain.library

data class UploadedLibraryFile(
    val relativePath: String,
    val sizeBytes: Long,
)
