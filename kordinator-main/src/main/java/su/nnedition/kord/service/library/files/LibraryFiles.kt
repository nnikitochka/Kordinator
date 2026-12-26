package su.nnedition.kord.service.library.files

import java.io.InputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Paths
import su.nnedition.kord.service.library.scan.CatalogTrackFile
import su.nnedition.kord.service.library.scan.UploadedLibraryFile
import su.nnedition.kord.service.media.MediaFolderService

internal class LibraryFiles(private val mediaFolderService: MediaFolderService) {
    fun streamFile(libraryId: Long, relativePath: String): CatalogTrackFile? {
        return try {
            if (libraryId !in 0..Int.MAX_VALUE.toLong()) return null
            val folderId = libraryId.toInt()
            val musicFolder = mediaFolderService.getMusicFolderById(folderId, true, true) ?: return null
            val root = musicFolder.path.toRealPath()
            val candidate = root.resolve(relativePath).normalize()
            if (!candidate.startsWith(root) || Files.isSymbolicLink(candidate)) return null
            val file = candidate.toRealPath()
            if (!file.startsWith(root) || !Files.isRegularFile(file)) return null
            val contentType = Files.probeContentType(file) ?: MIME_TYPES[file.fileName.toString().substringAfterLast('.', "").lowercase()]
                ?: "application/octet-stream"
            CatalogTrackFile(file, Files.size(file), contentType)
        } catch (_: Exception) {
            null
        }
    }

    fun uploadFile(libraryId: Long, relativePath: String, input: InputStream): UploadedLibraryFile {
        require(libraryId in 0..Int.MAX_VALUE.toLong()) { "Library ID is invalid" }
        val rawPath = Paths.get(relativePath.replace('\\', '/'))
        require(!rawPath.isAbsolute && !Regex("^[A-Za-z]:").containsMatchIn(relativePath) && rawPath.nameCount > 0 &&
            rawPath.none { it.toString() == ".." || it.toString().isBlank() }
        ) { "Upload path must be relative to the library" }
        val requestedPath = rawPath.normalize()
        require(requestedPath.nameCount > 0 && requestedPath.none { it.toString() == "." || it.toString().isBlank() }) {
            "Upload path must name a file inside the library"
        }
        val folder = requireNotNull(mediaFolderService.getMusicFolderById(libraryId.toInt(), true, true)) {
            "Library does not exist"
        }
        val root = folder.path.toRealPath()
        var parent = root
        val parentSegments = requestedPath.parent?.toList().orEmpty()
        parentSegments.forEach { segment ->
            parent = parent.resolve(segment.toString())
            if (Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) {
                require(!Files.isSymbolicLink(parent) && Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
                    "Upload path contains a non-directory or symbolic link"
                }
            } else {
                Files.createDirectory(parent)
            }
            require(parent.toRealPath().startsWith(root)) { "Upload path is outside the library" }
        }
        val target = parent.resolve(requestedPath.fileName.toString()).normalize()
        require(target.startsWith(root) && !Files.isSymbolicLink(target)) { "Upload path is outside the library" }
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            throw FileAlreadyExistsException(target.toString())
        }
        val temporary = Files.createTempFile(parent, ".kordinator-upload-", ".tmp")
        try {
            var total = 0L
            input.use { source ->
                Files.newOutputStream(temporary).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_UPLOAD_BYTES) { "Upload exceeds the 2 GiB limit" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            require(parent.toRealPath().startsWith(root) && !Files.isSymbolicLink(target)) {
                "Upload path changed while writing"
            }
            Files.move(temporary, target)
            return UploadedLibraryFile(root.relativize(target).toString().replace('\\', '/'), total)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private companion object {
        const val MAX_UPLOAD_BYTES = 2L * 1024 * 1024 * 1024
        val MIME_TYPES = mapOf("mp3" to "audio/mpeg", "flac" to "audio/flac", "ogg" to "audio/ogg", "opus" to "audio/ogg", "m4a" to "audio/mp4")
    }
}
