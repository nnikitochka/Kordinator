package su.nnedition.kord.dao.auth

import java.sql.Connection
import java.sql.SQLException
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.dao.audit.TransactionalAuditRecorder
import su.nnedition.kord.dao.user.UserTransferStatisticsDao
import su.nnedition.kord.dao.writeTransaction
import su.nnedition.kord.dao.AccountWorkScope
import su.nnedition.kord.domain.user.AccountConflictException
import su.nnedition.kord.domain.user.LocalUserAccount
import su.nnedition.kord.repository.user.UserTransferStatisticsRepository
import su.nnedition.kord.repository.auth.AccountWriteScope
import su.nnedition.kord.repository.auth.LibraryAccessRepository
import su.nnedition.kord.repository.auth.LocalAuthRepository
import su.nnedition.kord.repository.auth.SessionRepository

class LocalAuthDao(
    private val source: DataSource,
    private val audit: TransactionalAuditRecorder? = null,
) : LocalAuthRepository {
    override val players = ClientPlayerDao(source)
    override val sessions: SessionRepository = SessionDao(source)
    override val libraries: LibraryAccessRepository = LibraryAccessDao(source)
    override val transferStatistics: UserTransferStatisticsRepository = UserTransferStatisticsDao(source)

    override fun <T> write(action: AccountWriteScope.() -> T): T =
        source.writeTransaction { AccountWorkScope(it).use { scope -> AccountTransaction(scope, audit).action() } }

    override fun <T> serializable(action: AccountWriteScope.() -> T): T =
        source.connection.use { connection ->
            val previous = connection.transactionIsolation
            connection.transactionIsolation = Connection.TRANSACTION_SERIALIZABLE
            try {
                connection.writeTransaction { AccountWorkScope(it).use { scope -> AccountTransaction(scope, audit).action() } }
            } finally {
                connection.transactionIsolation = previous
            }
        }

    override fun users(): List<LocalUserAccount> = source.connection.use { connection ->
        connection.prepareStatement("SELECT id, username, role, enabled, email FROM local_user ORDER BY username").use { statement ->
            statement.executeQuery().use { rows ->
                buildList { while (rows.next()) add(rows.account()) }
            }
        }
    }

    override fun requiresInitialAdmin(): Boolean = source.connection.use { connection ->
        connection.prepareStatement(
            "SELECT completed, (SELECT COUNT(*) FROM local_user) AS user_count FROM initial_setup WHERE id = 1",
        ).use { statement ->
            statement.executeQuery().use { rows ->
                check(rows.next()) { "Initial setup state is missing" }
                !rows.getBoolean("completed") && rows.getLong("user_count") == 0L
            }
        }
    }

    override fun createInitialAdmin(username: String, passwordHash: String, createdAt: Instant): Long = try {
        serializable {
            claimInitialSetup()
            insertUser(username, passwordHash, "ADMIN", null, createdAt)
        }
    } catch (failure: SQLException) {
        if (failure.sqlState?.startsWith("40") == true) {
            throw IllegalStateException("Initial administrator setup conflicted with another request", failure)
        }
        throw failure
    }

    override fun <T> updateIdentity(action: AccountWriteScope.() -> T): T = try {
        write(action)
    } catch (failure: SQLException) {
        if (failure.sqlState?.startsWith("23") == true) throw AccountConflictException(failure)
        throw failure
    }
}
