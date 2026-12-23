package su.nnedition.kord.service.media

import su.nnedition.kord.domain.CoverArtSource
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.Locale

/** Один приоритет источников для сканера и HTTP; каждый потребитель решает, какие данные читать. */
internal fun <T : Any> selectCoverArt(
    source: CoverArtSource,
    masks: Set<String>,
    files: () -> Collection<Path>,
    tagCandidates: () -> Sequence<Path>,
    fromFile: (Path) -> T?,
    fromTag: (Path) -> T?,
): T? {
    fun file(): T? {
        val candidates = files().mapNotNull { path ->
            val name = path.fileName.toString().lowercase(Locale.ROOT)
            if (name.startsWith('.') || masks.none { name.endsWith(it) }) null else path to name
        }
        return masks.asSequence().flatMap { mask ->
            candidates.asSequence()
                .filter { (_, name) -> name.endsWith(mask) }
                .map { (path, _) -> path }
                .sortedBy { it.fileName.toString() }
        }.distinct()
            .filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
            .firstNotNullOfOrNull(fromFile)
    }

    fun tag(): T? = tagCandidates()
        .filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
        .firstNotNullOfOrNull(fromTag)

    return when (source) {
        CoverArtSource.FILE_TAG -> file() ?: tag()
        CoverArtSource.TAG_FILE -> tag() ?: file()
        CoverArtSource.FILE -> file()
        CoverArtSource.TAG -> tag()
    }
}
