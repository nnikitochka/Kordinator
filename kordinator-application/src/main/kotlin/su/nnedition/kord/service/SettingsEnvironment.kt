package su.nnedition.kord.service

import su.nnedition.kord.util.Util
import su.nnedition.kord.runtime.config.RuntimePropertyFiles
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** Расположение файлов конфигурации сервера. */
object SettingsEnvironment {
    private val log = LoggerFactory.getLogger(SettingsEnvironment::class.java)
    @JvmStatic
    fun getKordinatorHome(): Path {
        val overrideHome = System.getProperty("kordinator.home")
        val oldHome = System.getProperty("libresonic.home")
        val home = when {
            overrideHome != null -> Paths.get(overrideHome)
            oldHome != null -> Paths.get(oldHome)
            Util.isWindows() -> Paths.get("c:/kordinator")
            else -> Paths.get("/var/kordinator")
        }
        ensureDirectoryPresent(home)
        return home
    }

    @JvmStatic
    fun getDefaultJDBCUrl(): String = getDefaultJDBCUrl(getKordinatorHome())

    internal fun getDefaultJDBCUrl(home: Path): String {
        return "jdbc:hsqldb:file:${home.resolve("db").resolve(RuntimePropertyFiles.fileSystemAppName(home))}" +
            ";hsqldb.tx=mvcc;sql.enforce_size=false;sql.char_literal=false;sql.nulls_first=false;" +
            "sql.pad_space=false;hsqldb.defrag_limit=50;shutdown=true"
    }

    @JvmStatic
    fun getDefaultJDBCUsername(): String = "sa"

    @JvmStatic
    fun getDefaultJDBCPassword(): String = ""

    fun getDefaultLogFile(home: Path): String = home.resolve("${RuntimePropertyFiles.fileSystemAppName(home)}.log").toString()

    internal fun ensureDirectoryPresent(home: Path) {
        if (!Files.exists(home) || !Files.isDirectory(home)) {
            try {
                Files.createDirectories(home)
            } catch (failure: Exception) {
                log.error("Could not create or see home directory {}", home, failure)
                val message = "The directory $home does not exist. Please create it and make it writable. " +
                    "(Set -Dkordinator.home=... or --kordinator.home=... when starting the server.)"
                throw RuntimeException(message)
            }
        }
    }
}
