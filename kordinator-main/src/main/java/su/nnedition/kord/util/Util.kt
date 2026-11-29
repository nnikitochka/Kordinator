package su.nnedition.kord.util

import kotlinx.serialization.encodeToString
import su.nnedition.kord.serialization.KordinatorJson
import su.nnedition.kord.serialization.IndexStatisticsJson
import su.nnedition.kord.domain.MediaLibraryStatistics
import com.google.common.primitives.Ints
import jakarta.validation.ConstraintViolation
import jakarta.validation.Validation
import jakarta.validation.Validator
import org.apache.commons.lang3.SystemUtils
import org.hibernate.validator.messageinterpolation.ParameterMessageInterpolator
import org.slf4j.LoggerFactory
import java.util.LinkedHashMap
import java.util.stream.Collectors
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory

/** Miscellaneous general utility methods. */
object Util {
    private val log = LoggerFactory.getLogger(Util::class.java)
    private const val URL_SENSITIVE_REPLACEMENT_STRING = "<hidden>"

    @JvmStatic
    fun getDefaultMusicFolder(): String {
        val defaultFolder = if (isWindows()) "c:\\music" else "/var/music"
        return System.getProperty("kordinator.defaultMusicFolder", defaultFolder)
    }

    @JvmStatic
    fun getDefaultPlaylistFolder(): String {
        val defaultFolder = if (isWindows()) "c:\\playlists" else "/var/playlists"
        return System.getProperty("kordinator.defaultPlaylistFolder", defaultFolder)
    }

    @JvmStatic
    fun isWindows(): Boolean = SystemUtils.IS_OS_WINDOWS

    @JvmStatic
    fun <T> subList(list: List<T>, offset: Long, max: Long): List<T> =
        if (list.size == Int.MAX_VALUE) {
            list.stream().skip(offset).limit(max).collect(Collectors.toList())
        } else {
            list.subList(
                minOf(list.size, Ints.saturatedCast(offset)),
                minOf(list.size, Ints.saturatedCast(offset + max)),
            )
        }

    @JvmStatic
    fun toIntArray(values: List<Int?>?): IntArray {
        if (values == null) return IntArray(0)
        return IntArray(values.size) { index -> values[index]!! }
    }

    inline fun <reified T> debugObject(value: T): String =
        runCatching { KordinatorJson.storage.encodeToString(value) }.getOrDefault("")

    /** Return a URL with sensitive authentication parameters anonymized. */
    @JvmStatic
    fun anonymizeUrl(url: String): String {
        val fragmentStart = url.indexOf('#')
        val fragment = if (fragmentStart < 0) "" else url.substring(fragmentStart)
        val urlWithoutFragment = if (fragmentStart < 0) url else url.substring(0, fragmentStart)
        val queryStart = urlWithoutFragment.indexOf('?')
        if (queryStart < 0) {
            // Normalize an incomplete IPv6 authority to an empty address literal.
            if (urlWithoutFragment.matches(Regex("(?i)^https?://\\[[^]]*$"))) {
                return urlWithoutFragment.substring(0, urlWithoutFragment.indexOf('[')) + "[]" + fragment
            }
            return url
        }

        val query = urlWithoutFragment.substring(queryStart + 1)
        if (query.isEmpty()) return urlWithoutFragment.substring(0, queryStart) + fragment
        val queryParameters = LinkedHashMap<String, MutableList<String>>()
        for (parameter in query.split('&')) {
            if (parameter.isEmpty()) continue
            val equals = parameter.indexOf('=')
            val name = if (equals < 0) parameter else parameter.substring(0, equals)
            val value = if (equals < 0) "" else parameter.substring(equals + 1)
            queryParameters.computeIfAbsent(name) { ArrayList() }.add(value)
        }

        // replaceQueryParam removes all values and appends one replacement at the end.
        for (sensitiveName in listOf("p", "t", "s", "u")) {
            if (queryParameters.containsKey(sensitiveName)) {
                queryParameters.remove(sensitiveName)
                queryParameters[sensitiveName] = mutableListOf(URL_SENSITIVE_REPLACEMENT_STRING)
            }
        }

        val anonymized = StringBuilder(urlWithoutFragment.substring(0, queryStart)).append('?')
        var first = true
        for ((name, values) in queryParameters) {
            for (value in values) {
                if (!first) anonymized.append('&')
                first = false
                anonymized.append(name).append('=').append(value)
            }
        }
        return anonymized.append(fragment).toString()
    }

    /** Return true if the given object is an instance of the named class. */
    @JvmStatic
    fun isInstanceOfClassName(value: Any?, className: String): Boolean = try {
        Class.forName(className).isInstance(value)
    } catch (_: ClassNotFoundException) {
        false
    }

    inline fun <reified T> toJson(value: T): String? =
        runCatching { KordinatorJson.storage.encodeToString(value) }.getOrNull()

    inline fun <reified T> fromJson(json: String): T? =
        runCatching { KordinatorJson.storage.decodeFromString<T>(json) }.getOrNull()

    @JvmStatic
    fun objectToStringMap(value: MediaLibraryStatistics?): Map<String, String>? = IndexStatisticsJson.encode(value)

    @JvmStatic
    fun <T> stringMapToObject(clazz: Class<T>, data: Map<String, String>): T {
        require(clazz == MediaLibraryStatistics::class.java) { "Only index statistics use string-map persistence" }
        return clazz.cast(IndexStatisticsJson.decode(data))
    }

    @JvmStatic
    fun <T> stringMapToValidObject(clazz: Class<T>, data: Map<String, String>): T {
        val value = stringMapToObject(clazz, data)
        if (BeanValidation.validator.validate(value).isNotEmpty()) {
            throw IllegalArgumentException("Created object was not valid")
        }
        return value
    }

    @JvmStatic
    fun getDaemonThreadfactory(prefixName: String): ThreadFactory = ThreadFactory { runnable ->
        Executors.defaultThreadFactory().newThread(runnable).apply {
            isDaemon = true
            name = "$prefixName-$name"
        }
    }

    private object BeanValidation {
        val validator: Validator = Validation.byDefaultProvider().configure()
            .messageInterpolator(ParameterMessageInterpolator())
            .buildValidatorFactory().use { it.validator }
    }
}
