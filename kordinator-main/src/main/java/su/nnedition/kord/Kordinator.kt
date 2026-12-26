package su.nnedition.kord

import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.cli.createInitialAdmin
import su.nnedition.kord.runtime.RuntimeCompositionRoot
import su.nnedition.kord.runtime.RuntimeConfigurationLoader
import su.nnedition.kord.runtime.ServerComposition

object Kordinator {
    @JvmStatic
    fun main(args: Array<String>) {
        val configuration = RuntimeConfigurationLoader().load(args, System.getProperties(), System.getenv(), null)
        System.setProperty("kordinator.home", configuration.kordinatorHome.toString())
        val runtime = RuntimeCompositionRoot(configuration)
        val lifecycle = runtime.lifecycleRegistry
        Runtime.getRuntime().addShutdownHook(Thread({
            if (!lifecycle.isShuttingDown()) lifecycle.shutdown()
        }, "kordinator-shutdown"))

        try {
            val services = ServerComposition(runtime)
            if (configuration.getBooleanProperty("kordinator.create-admin", false)) {
                createInitialAdmin(services.auth)
                return
            }

            val host = configuration.getProperty("kordinator.http.host") ?: "0.0.0.0"
            val port = configuration.getIntProperty("kordinator.http.port", 8080)
            val api = services.api
            val server = embeddedServer(Netty, host = host, port = port) {
                configureApiRouting(api)
            }
            lifecycle.registerShutdown("ktor-server") {
                server.stop(1_000, 5_000)
            }
            server.start(wait = true)
        } finally {
            if (!lifecycle.isShuttingDown()) lifecycle.shutdown()
        }
    }
}
