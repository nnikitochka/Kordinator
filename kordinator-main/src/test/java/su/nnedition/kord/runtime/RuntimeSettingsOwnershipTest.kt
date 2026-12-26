package su.nnedition.kord.runtime

import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import javax.sql.DataSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions

class RuntimeSettingsOwnershipTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun opensAndPersistsOnlyTheOwnedHomeWithTwoConcurrentRuntimeLifetimes() {
        val firstHome = temp.resolve("first")
        val legacyHome = temp.resolve("libresonic")
        val unrelatedHome = temp.resolve("unrelated")
        val oldHome = System.setProperty("kordinator.home", unrelatedHome.toString())
        val first = runtime(firstHome)
        val second = runtime(legacyHome)
        val firstSource = mock(DataSource::class.java)
        val secondSource = mock(DataSource::class.java)
        try {
            assertFalse(Files.exists(firstHome))
            assertFalse(Files.exists(legacyHome))
            first.createPersistenceGraph(firstSource)
            second.createPersistenceGraph(secondSource)
            assertFalse(Files.exists(firstHome))
            assertFalse(Files.exists(legacyHome))

            val firstProperties = first.createConfigurationPropertiesService()
            assertSame(firstProperties, first.createConfigurationPropertiesService())
            assertTrue(Files.isRegularFile(firstHome.resolve("kordinator.properties")))
            assertFalse(Files.exists(legacyHome))

            val secondSettings = second.createSettingsService()
            val secondProperties = second.createConfigurationPropertiesService()
            assertNotSame(firstProperties, secondProperties)
            assertSame(secondSettings, second.createSettingsService())
            assertSame(secondProperties, second.createConfigurationPropertiesService())
            assertTrue(Files.isRegularFile(legacyHome.resolve("libresonic.properties")))
            assertFalse(Files.exists(legacyHome.resolve("kordinator.properties")))

            val firstSettings = first.createSettingsService()
            assertSame(firstSettings, first.createSettingsService())
            assertEquals(firstHome, firstSettings.buildSpelContext()["KORDINATOR_HOME"])
            assertEquals(legacyHome, secondSettings.buildSpelContext()["KORDINATOR_HOME"])
            assertEquals(firstHome.resolve("kordinator.log").toString(), firstSettings.getLogFile())
            assertEquals(legacyHome.resolve("libresonic.log").toString(), secondSettings.getLogFile())

            firstSettings.setWelcomeTitle("first title")
            firstSettings.save()
            assertFalse(secondProperties.containsKey("WelcomeTitle"))

            secondSettings.setWelcomeTitle("second title")
            secondSettings.save()
            assertEquals("first title", firstProperties.getString("WelcomeTitle"))
            assertEquals("second title", secondProperties.getString("WelcomeTitle"))
            firstSettings.setWelcomeTitle("first updated")
            firstSettings.save()

            // Используем загрузчик запуска для проверки реальных файлов на диске, а не изменяемого снимка.
            assertEquals("first updated", reload(firstHome).getProperty("WelcomeTitle"))
            assertEquals("second title", reload(legacyHome).getProperty("WelcomeTitle"))
            assertEquals("cli title", reload(firstHome, "--WelcomeTitle=cli title").getProperty("WelcomeTitle"))
            assertEquals(unrelatedHome.toString(), System.getProperty("kordinator.home"))
            assertFalse(Files.exists(unrelatedHome))
            verifyNoInteractions(firstSource, secondSource)
        } finally {
            try {
                try {
                    first.lifecycleRegistry.shutdown()
                } finally {
                    second.lifecycleRegistry.shutdown()
                }
            } finally {
                if (oldHome == null) System.clearProperty("kordinator.home")
                else System.setProperty("kordinator.home", oldHome)
            }
        }
    }

    private fun runtime(home: Path) = RuntimeCompositionRoot(
        RuntimeConfiguration(mapOf("kordinator.home" to home.toString())),
    )

    private fun reload(home: Path, vararg args: String) = RuntimeConfigurationLoader().load(
        arrayOf("--kordinator.home=$home", *args), Properties(), emptyMap(), Properties(),
    )
}
