package su.nnedition.kord.service.transcoding

import com.google.common.cache.CacheBuilder
import com.google.common.cache.CacheLoader
import org.apache.commons.lang3.StringUtils
import org.slf4j.LoggerFactory
import su.nnedition.kord.util.StringUtil
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** Поиск и кэш исполняемых файлов одного сервера. Сначала проверяется его каталог, затем PATH. */
class TranscodingTools(private val root: Path) {
    private val log = LoggerFactory.getLogger(TranscodingTools::class.java)
    private val executables = CacheBuilder.newBuilder()
        .expireAfterAccess(8, TimeUnit.HOURS)
        .build(object : CacheLoader<String, String>() {
            override fun load(executable: String): String = sequenceOf(
                directory.resolve(executable).toString(),
                executable,
            ).distinct().firstOrNull(::isExecutableInstalled) ?: throw NoSuchElementException(executable)
        })

    val directory: Path
        get() {
            if (!Files.isDirectory(root)) {
                try {
                    Files.createDirectories(root)
                } catch (failure: IOException) {
                    log.warn("Failed to create transcoding directory {}", root, failure)
                }
            }
            return root
        }

    internal fun find(executable: String): String? = try {
        executables.get(executable)
    } catch (_: Exception) {
        null
    }

    internal fun resolve(executable: String): String = find(executable) ?: executable

    fun command(command: String, variables: Map<String, String?>): ProcessBuilder {
        val replacements = variables.filterValues { it != null }
        val keys = replacements.keys.toTypedArray()
        val values = replacements.values.filterNotNull().toTypedArray()
        val args = StringUtil.split(command).mapIndexed { index, segment ->
            if (index == 0) resolve(segment) else StringUtils.replaceEach(segment, keys, values)
        }
        return ProcessBuilder(args)
    }

    private fun isExecutableInstalled(executable: String): Boolean {
        var process: Process? = null
        return try {
            process = ProcessBuilder(executable).start()
            log.debug("{} exists and can be executed. Last executed {}", executable, process.info().startInstant())
            true
        } catch (failure: IOException) {
            log.debug("{} cannot be executed", executable, failure)
            false
        } finally {
            process?.destroy()
        }
    }
}
