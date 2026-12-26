package su.nnedition.kord.security

fun interface PasswordRecoveryEmailSender {
    fun send(recipient: String, subject: String, body: String)
}