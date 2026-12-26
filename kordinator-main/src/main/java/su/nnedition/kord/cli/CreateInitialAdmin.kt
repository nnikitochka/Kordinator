package su.nnedition.kord.cli

import java.io.Console
import su.nnedition.kord.security.LocalAuthService

internal fun createInitialAdmin(auth: LocalAuthService, console: Console? = System.console()) {
    checkNotNull(console) { "--kordinator.create-admin requires an interactive terminal" }
    val username = checkNotNull(console.readLine("Administrator username: ")) { "Missing administrator username" }.trim()
    val password = checkNotNull(console.readPassword("Administrator password (minimum 12 characters): ")) {
        "Missing administrator password"
    }
    var confirmation: CharArray? = null
    try {
        confirmation = console.readPassword("Confirm administrator password: ")
        require(password.contentEquals(confirmation)) { "Passwords do not match" }
        auth.createInitialAdmin(username, String(password))
        console.printf("Administrator created. Start the server without --kordinator.create-admin.%n")
    } finally {
        password.fill('\u0000')
        confirmation?.fill('\u0000')
    }
}
