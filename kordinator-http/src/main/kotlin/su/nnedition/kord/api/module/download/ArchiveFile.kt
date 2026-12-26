package su.nnedition.kord.api.module.download

import java.nio.file.Path

internal data class ArchiveFile(val path: Path?, val name: String, val bytes: ByteArray? = null)
