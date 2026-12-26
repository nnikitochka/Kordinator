package su.nnedition.kord.dao

import java.sql.Connection

/** Не позволяет типизированной области аккаунта использовать соединение вне синхронного блока. */
internal class AccountWorkScope(connection: Connection) : AutoCloseable {
    private val owner = Thread.currentThread()
    private var opened: Connection? = connection

    val connection: Connection
        get() {
            check(Thread.currentThread() === owner) { "Account repository scope belongs to another thread" }
            return checkNotNull(opened) { "Account repository scope is no longer active" }
        }

    override fun close() {
        opened = null
    }
}
