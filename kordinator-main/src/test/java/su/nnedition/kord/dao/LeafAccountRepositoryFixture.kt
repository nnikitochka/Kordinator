package su.nnedition.kord.dao

import org.hsqldb.jdbc.JDBCDataSource
import su.nnedition.kord.runtime.KordinatorDatabase
import java.util.UUID

/** Синтетическая схема учётных записей в памяти с двумя пользователями без действительных учётных данных. */
internal class LeafAccountRepositoryFixture : AutoCloseable {
    val source = JDBCDataSource().apply {
        setUrl("jdbc:hsqldb:mem:leaf_repositories_${UUID.randomUUID()};hsqldb.tx=mvcc")
        setUser("sa")
        setPassword("")
    }
    val owner: Long
    val reader: Long

    init {
        try {
            KordinatorDatabase.migrate(source)
            owner = createAccount("owner")
            reader = createAccount("reader")
        } catch (failure: Throwable) {
            try {
                close()
            } catch (cleanupFailure: Throwable) {
                if (cleanupFailure !== failure) failure.addSuppressed(cleanupFailure)
            }
            throw failure
        }
    }

    private fun createAccount(name: String): Long = source.connection.use { connection ->
        connection.prepareStatement(
            "INSERT INTO local_user (username, password_hash, role) VALUES (?, ?, 'USER')",
            arrayOf("id"),
        ).use { statement ->
            statement.setString(1, name)
            statement.setString(2, "synthetic-unused")
            check(statement.executeUpdate() == 1)
            statement.generatedKeys.use { keys -> check(keys.next()); keys.getLong(1) }
        }
    }

    override fun close() {
        source.connection.use { connection ->
            connection.createStatement().use { it.execute("SHUTDOWN") }
        }
    }
}
