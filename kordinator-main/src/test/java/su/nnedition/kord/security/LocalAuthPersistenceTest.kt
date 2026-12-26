package su.nnedition.kord.security

import java.sql.SQLException
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.hsqldb.jdbc.JDBCDataSource
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.dao.audit.TransactionalAuditRecorder
import su.nnedition.kord.audit.AuditResult
import su.nnedition.kord.audit.InitiatorType
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.domain.user.AccountConflictException
import su.nnedition.kord.runtime.KordinatorDatabase

class LocalAuthPersistenceTest {
    private val source = JDBCDataSource().apply {
        setUrl("jdbc:hsqldb:mem:auth_" + UUID.randomUUID() + ";hsqldb.tx=mvcc")
        setUser("sa")
    }
    private val auth = LocalAuthService(LocalAuthDao(source))
    private val password = "original test password"
    private val replacement = "replacement test password"
    private val email = "listener@example.org"
    private var userId = 0L

    @BeforeEach
    fun setup() {
        KordinatorDatabase.migrate(source)
        auth.createInitialAdmin("owner", password)
        userId = auth.createUser("listener", password, email = email)
    }

    @AfterEach
    fun shutdown() {
        source.connection.use { it.createStatement().use { statement -> statement.execute("SHUTDOWN") } }
    }

    @Test
    fun transactionScopesCannotBeUsedAfterTheCallback() {
        val repository: su.nnedition.kord.repository.auth.LocalAuthRepository = LocalAuthDao(source)
        val escaped = repository.write { this to passwords }
        assertFailsWith<IllegalStateException> { escaped.first.account(userId) }
        assertFailsWith<IllegalStateException> { escaped.second.credentials(userId) }
        assertEquals("listener", repository.write { account(userId)?.username })
    }

    @Test
    fun failedAuditPreservesPasswordSessionAndRecoveryToken() {
        val session = assertNotNull(auth.login("listener", password))
        val recovery = assertNotNull(auth.createPasswordRecovery(email))
        val event = AuditEvent("user", "reset", InitiatorType.USER, result = AuditResult.SUCCESS)
        val recorder = TransactionalAuditRecorder { connection, entry ->
            assertFalse(connection.autoCommit)
            assertEquals(userId.toString(), entry.targetId)
            assertEquals("listener", entry.targetName)
            throw SQLException("Cannot append to journal")
        }
        val audited = LocalAuthService(LocalAuthDao(source, recorder))
        assertFailsWith<SQLException> {
            audited.resetPasswordWithRecoveryToken(recovery.token, replacement, event)
        }
        assertNotNull(auth.authenticate(session.token))
        assertNotNull(auth.login("listener", password))
        assertTrue(auth.resetPasswordWithRecoveryToken(recovery.token, replacement))
        assertNull(auth.authenticate(session.token))
        assertFalse(auth.resetPasswordWithRecoveryToken(recovery.token, password))
        assertNotNull(auth.login("listener", replacement))
    }

    @Test
    fun libraryAssignmentsAreReflectedInAnExistingSession() {
        val session = assertNotNull(auth.login("listener", password))
        assertNull(auth.allowedLibraries(-1))
        assertFalse(auth.setAllowedLibraries(-1, setOf(1L)))
        assertEquals(emptySet(), auth.allowedLibraries(userId))
        assertTrue(auth.setAllowedLibraries(userId, setOf(0L, 7L)))
        assertEquals(setOf(0L, 7L), auth.authenticate(session.token)?.allowedLibraryIds)
        assertFailsWith<IllegalArgumentException> { auth.setAllowedLibraries(userId, setOf(-1L)) }
        assertEquals(1, auth.removeLibraryAccess(7))
        assertEquals(setOf(0L), auth.allowedLibraries(userId))
        assertTrue(auth.setAllowedLibraries(userId, emptySet()))
        assertEquals(emptySet(), auth.authenticate(session.token)?.allowedLibraryIds)
    }

    @Test
    fun conflictingRenameAndEmailChangeKeepExistingAccountAndRecovery() {
        val owner = auth.users().single { it.role == "ADMIN" }
        val recovery = assertNotNull(auth.createPasswordRecovery(email))
        assertFailsWith<AccountConflictException> { auth.renameUser(userId, owner.username) }
        assertFailsWith<AccountConflictException> { auth.setUserEmail(owner.id, email) }
        assertEquals("listener", auth.users().single { it.id == userId }.username)
        assertNull(auth.users().single { it.id == owner.id }.email)
        assertTrue(auth.resetPasswordWithRecoveryToken(recovery.token, replacement))
    }

    @Test
    fun disablingAnAccountInvalidatesSessionsAndRecoveryEvenAfterReactivation() {
        val session = assertNotNull(auth.login("listener", password))
        val recovery = assertNotNull(auth.createPasswordRecovery(email))
        assertTrue(auth.setUserEnabled(userId, false))
        assertNull(auth.login("listener", password))
        assertTrue(auth.setUserEnabled(userId, true))
        assertNull(auth.authenticate(session.token))
        assertFalse(auth.resetPasswordWithRecoveryToken(recovery.token, replacement))
        assertNotNull(auth.login("listener", password))
    }
}
