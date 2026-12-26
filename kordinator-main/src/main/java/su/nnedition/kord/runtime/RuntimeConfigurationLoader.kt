package su.nnedition.kord.runtime

import java.util.Properties
import org.apache.commons.configuration2.Configuration
import su.nnedition.kord.cli.parseCommandLineProperties
import su.nnedition.kord.runtime.config.RuntimePropertyFiles
import su.nnedition.kord.runtime.config.RuntimePropertySources
import su.nnedition.kord.runtime.config.lookupEnvironment
import su.nnedition.kord.runtime.config.toPropertyMap

/** Загружает параметры запуска из процесса, ресурсов приложения и настроенного домашнего каталога. */
class RuntimeConfigurationLoader {
    fun load(): RuntimeConfiguration = load(emptyArray(), System.getProperties(), System.getenv(), null)

    fun load(
        cliArgs: Array<out String?>?,
        jvmProperties: Properties?,
        environment: Map<String, String>?,
        applicationProperties: Properties?,
    ): RuntimeConfiguration = load(cliArgs, jvmProperties, environment, applicationProperties, kordinatorProperties = null)

    fun load(
        cliArgs: Array<out String?>?,
        jvmProperties: Properties?,
        environment: Map<String, String>?,
        applicationProperties: Properties?,
        kordinatorProperties: Map<String, String>?,
    ): RuntimeConfiguration {
        val sources = RuntimePropertySources(
            arguments = parseCliArgs(cliArgs),
            systemProperties = jvmProperties.toPropertyMap(),
            environment = environment.orEmpty().toMap(),
            application = (applicationProperties ?: RuntimePropertyFiles.application()).toPropertyMap(),
        )
        return sources.resolve(kordinatorProperties ?: RuntimePropertyFiles.readHome(sources.home))
    }

    fun load(
        cliArgs: Array<out String?>?,
        jvmProperties: Properties?,
        environment: Map<String, String>?,
        applicationProperties: Properties?,
        kordinatorConfig: Configuration?,
    ): RuntimeConfiguration = load(cliArgs, jvmProperties, environment, applicationProperties, kordinatorConfig.toPropertyMap())

    companion object {
        @JvmStatic
        fun lookupEnv(env: Map<String, String>?, key: String?): String? =
            if (env == null || key == null) null else lookupEnvironment(env, key)

        @JvmStatic
        fun parseCliArgs(args: Array<out String?>?): Map<String, String> = parseCommandLineProperties(args)
    }
}
