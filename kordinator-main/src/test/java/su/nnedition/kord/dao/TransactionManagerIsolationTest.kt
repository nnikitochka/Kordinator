package su.nnedition.kord.dao

import org.hsqldb.jdbc.JDBCDataSource
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import java.sql.Connection
import java.util.UUID
import javax.sql.DataSource
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Только отдельные каталоги HSQLDB в памяти, без пользовательских БД. */
@Timeout(15)
class TransactionManagerIsolationTest {
    private val sources = mutableListOf<JDBCDataSource>()

    @AfterEach
    fun closeDatabases() {
        for (source in sources) {
            source.connection.use { connection ->
                connection.createStatement().use { it.execute("SHUTDOWN") }
            }
        }
    }

    @Test
    fun outerRollbackDoesNotAffectIndependentDataSourceOrItsRequiredTransaction() {
        val first = JdbcHelper(source())
        val second = JdbcHelper(source())
        val firstManager = first.getTransactionManager()
        val secondManager = second.getTransactionManager()
        firstManager.executeWithoutResult { outer ->
            assertTrue(outer.isNewTransaction())
            val firstConnection = firstManager.getConnection()
            insert(first, "discard from A")

            // Независимая операция B вне её транзакции не должна писать в A.
            insert(second, "auto B")
            secondManager.executeWithoutResult { inner ->
                assertTrue(inner.isNewTransaction())
                assertNotSame(firstConnection, secondManager.getConnection())
                insert(second, "commit B")
                firstManager.executeWithoutResult { nested ->
                    assertFalse(nested.isNewTransaction())
                    assertSame(firstConnection, firstManager.getConnection())
                    insert(first, "also discard from A")
                }
            }
            assertSame(firstConnection, firstManager.getConnection())
            outer.setRollbackOnly()
        }
        assertEquals(emptyList(), names(first))
        assertEquals(listOf("auto B", "commit B"), names(second))
    }

    @Test
    fun caughtFailureInOtherOwnerDoesNotSetOuterRollbackOnly() {
        val first = JdbcHelper(source())
        val second = JdbcHelper(source())
        first.getTransactionManager().executeWithoutResult {
            insert(first, "commit A")
            assertFailsWith<IllegalStateException> {
                second.getTransactionManager().executeWithoutResult { inner ->
                    assertTrue(inner.isNewTransaction())
                    insert(second, "discard from B")
                    error("Ошибка только в транзакции B")
                }
            }
            insert(first, "continue A")
        }
        assertEquals(listOf("commit A", "continue A"), names(first))
        assertEquals(emptyList(), names(second))
    }

    @Test
    fun requiredSharesOnlyExplicitOwnerAndPropagatesRollbackOnly() {
        val source = source()
        val first = JdbcHelper(source)
        val manager = first.getTransactionManager()
        val shared = JdbcHelper(source, manager)
        val unrelated = JdbcHelper(source).getTransactionManager()
        manager.executeWithoutResult { outer ->
            assertTrue(outer.isNewTransaction())
            val connection = manager.getConnection()
            val otherConnection = unrelated.getConnection()
            try {
                assertNotSame(connection, otherConnection)
            } finally {
                unrelated.releaseConnection(otherConnection)
            }
            insert(first, "first")
            shared.getTransactionManager().executeWithoutResult { inner ->
                assertFalse(inner.isNewTransaction())
                assertSame(connection, shared.getTransactionManager().getConnection())
                insert(shared, "shared")
                assertEquals(listOf("first", "shared"), names(first))
                inner.setRollbackOnly()
            }
        }
        assertEquals(emptyList(), names(first))

        manager.executeWithoutResult {
            insert(first, "first")
            assertFailsWith<IllegalStateException> {
                shared.getTransactionManager().executeWithoutResult {
                    insert(shared, "shared")
                    error("Ошибка вложенной транзакции того же менеджера")
                }
            }
        }
        assertEquals(emptyList(), names(first))
    }

    @Test
    fun requiresNewRestoresParentConnectionAndCommitsIndependently() {
        val helper = JdbcHelper(source())
        val manager = helper.getTransactionManager()
        val definition = TransactionManager.TransactionDefinition(
            TransactionManager.PROPAGATION_REQUIRES_NEW,
            TransactionManager.ISOLATION_DEFAULT,
        )
        lateinit var parent: Connection
        lateinit var child: Connection
        manager.executeWithoutResult { outer ->
            parent = manager.getConnection()
            insert(helper, "discard parent")
            // Разные таблицы исключают конфликт блокировок двоих писателей в одном каталоге.
            manager.executeWithoutResult(definition) { inner ->
                assertTrue(inner.isNewTransaction())
                child = manager.getConnection()
                assertNotSame(parent, child)
                helper.update("INSERT INTO inner_item (name) VALUES (?)", "commit child")
                assertFalse(child.isClosed)
            }
            assertTrue(child.isClosed)
            assertSame(parent, manager.getConnection())
            assertFalse(parent.isClosed)
            manager.executeWithoutResult(definition) { inner ->
                assertTrue(inner.isNewTransaction())
                helper.update("INSERT INTO inner_item (name) VALUES (?)", "discard child")
                inner.setRollbackOnly()
            }
            assertSame(parent, manager.getConnection())
            outer.setRollbackOnly()
        }
        assertTrue(parent.isClosed)
        assertEquals(emptyList(), names(helper))
        assertEquals(listOf("commit child"), helper.queryForList("SELECT name FROM inner_item ORDER BY name", String::class.java))
        manager.getConnection().let { fresh ->
            assertNotSame(parent, fresh)
            assertTrue(fresh.autoCommit)
            manager.releaseConnection(fresh)
            assertTrue(fresh.isClosed)
        }
    }

    @Test
    fun cannotPairHelperWithManagerOfDifferentSource() {
        val first = mock(DataSource::class.java)
        val second = mock(DataSource::class.java)
        assertFailsWith<IllegalArgumentException> { JdbcHelper(first, TransactionManager(second)) }
        verifyNoInteractions(first, second)
    }

    private fun source(): JDBCDataSource = JDBCDataSource().apply {
        setUrl("jdbc:hsqldb:mem:transaction_isolation_${UUID.randomUUID()};hsqldb.tx=mvcc")
        setUser("sa")
        setPassword("")
        sources.add(this)
        connection.use { conn ->
            conn.createStatement().use { statement ->
                statement.execute("CREATE TABLE tx_item (name VARCHAR(100) PRIMARY KEY)")
                statement.execute("CREATE TABLE inner_item (name VARCHAR(100) PRIMARY KEY)")
            }
        }
    }

    private fun insert(helper: JdbcHelper, name: String) {
        helper.update("INSERT INTO tx_item (name) VALUES (?)", name)
    }

    private fun names(helper: JdbcHelper): List<String> =
        helper.queryForList("SELECT name FROM tx_item ORDER BY name", String::class.java)
}
