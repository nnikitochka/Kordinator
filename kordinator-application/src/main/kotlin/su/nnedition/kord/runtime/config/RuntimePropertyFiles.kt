package su.nnedition.kord.runtime.config

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import org.apache.commons.configuration2.Configuration
import org.slf4j.LoggerFactory

internal fun Properties?.toPropertyMap(): Map<String, String> {
    if (this == null) return emptyMap()
    return stringPropertyNames().associateWith { getProperty(it) }
}

internal fun Configuration?.toPropertyMap(): Map<String, String> {
    if (this == null) return emptyMap()
    return buildMap {
        for (key in this@toPropertyMap.keys) {
            getProperty(key)?.let { put(key, it.toString()) }
        }
    }
}

internal object RuntimePropertyFiles {
    private const val RESOURCE = "/application.properties"
    private val log = LoggerFactory.getLogger(RuntimePropertyFiles::class.java)

    fun application(): Properties {
        val properties = Properties()
        try {
            javaClass.getResourceAsStream(RESOURCE)?.use(properties::load)
        } catch (failure: Exception) {
            log.warn("Could not load classpath properties from {}", RESOURCE, failure)
        }
        return properties
    }

    fun fileSystemAppName(home: Path): String = if ("libresonic" in home.toString()) "libresonic" else "kordinator"

    fun homeFile(home: Path): Path = home.resolve("${fileSystemAppName(home)}.properties")

    fun logFile(home: Path): Path = home.resolve("${fileSystemAppName(home)}.log")

    fun readHome(home: Path): Map<String, String> {
        val file = homeFile(home)
        if (!Files.isRegularFile(file)) return emptyMap()
        return try {
            val properties = Properties()
            Files.newInputStream(file).use(properties::load)
            properties.toPropertyMap()
        } catch (failure: IOException) {
            throw IllegalStateException("Could not load application properties from $file", failure)
        }
    }
}
