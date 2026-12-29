package su.nnedition.kord.runtime

import java.nio.file.Path
import java.sql.DriverManager
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.security.LocalAuthService

class DatabaseBaselineTest {
    @TempDir
    lateinit var home: Path

    @TestFactory
    fun initializeAndReopen() = listOf("hsqldb", "postgresql", "mysql", "mariadb").mapNotNull { engine ->
        val prefix = "KORDINATOR_TEST_${engine.uppercase()}"
        val url = if (engine == "hsqldb") "jdbc:hsqldb:mem:baseline_${UUID.randomUUID()}"
            else System.getenv("${prefix}_URL") ?: return@mapNotNull null
        dynamicTest(engine) {
            require(url.startsWith("jdbc:$engine:"))
            val user = if (engine == "hsqldb") "sa" else requireNotNull(System.getenv("${prefix}_USER"))
            val password = if (engine == "hsqldb") "" else System.getenv("${prefix}_PASSWORD").orEmpty()
            DriverManager.getConnection(url, user, password).use { connection ->
                connection.metaData.getTables(connection.catalog, connection.schema, "%", arrayOf("TABLE")).use {
                    assertFalse(it.next(), "Use an empty test database")
                }
                val configuration = RuntimeConfiguration(mapOf(
                    "kordinator.home" to home.resolve(engine).toString(),
                    RuntimeConfiguration.DATABASE_URL_KEY to url,
                    RuntimeConfiguration.DATABASE_USERNAME_KEY to user,
                    RuntimeConfiguration.DATABASE_PASSWORD_KEY to password,
                ))
                val initial = RuntimeCompositionRoot(configuration)
                val token = initial.lifecycleRegistry.use {
                    val auth = LocalAuthService(initial.createServerPersistence().auth)
                    val secret = UUID.randomUUID().toString()
                    auth.createInitialAdmin("owner", secret)
                    assertNotNull(auth.login("owner", secret)).token
                }
                val restarted = RuntimeCompositionRoot(configuration)
                restarted.lifecycleRegistry.use {
                    val auth = LocalAuthService(restarted.createServerPersistence().auth)
                    assertEquals("owner", auth.authenticate(token)?.username)
                }
                connection.createStatement().use { sql ->
                    sql.executeQuery("SELECT id FROM DATABASECHANGELOG ORDER BY id").use { rows ->
                        val ids = buildList { while (rows.next()) add(rows.getString(1)) }
                        assertEquals(listOf("kordinator-accounts-1", "kordinator-catalog-5", "registered-players"), ids)
                    }
                    sql.executeQuery("SELECT COUNT(DISTINCT id) FROM transcoding").use { rows ->
                        rows.next()
                        assertEquals(5, rows.getInt(1))
                    }
                }
            }
        }
    }
}
