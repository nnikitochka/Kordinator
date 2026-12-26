package su.nnedition.kord.runtime

import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import javax.sql.DataSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
            assertEquals("first updated", firstSettings.getWelcomeTitle())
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

    @Test
    fun readsUpdatedAndClearedValuesWithoutChangingTheStartupSnapshot() {
        val home = Files.createDirectory(temp.resolve("live"))
        Files.writeString(home.resolve("kordinator.properties"), """
            WelcomeSubtitle=before
            MusicFileTypes=mp3 wav
            CoverArtQuality=81
            FullScan=true
            ExcludePattern=old
            kordinator.database.url=jdbc:hsqldb:mem:original
        """.trimIndent())
        val config = reload(home)
        val root = RuntimeCompositionRoot(config)
        root.lifecycleRegistry.use {
            root.createPersistenceGraph(mock(DataSource::class.java))
            val settings = root.createSettingsService()
            assertEquals("before", settings.getWelcomeSubtitle())
            assertEquals(setOf("mp3", "wav"), settings.getMusicFileTypesSet())
            assertEquals(81, settings.getCoverArtQuality())
            assertTrue(settings.getFullScan())
            assertEquals("old", settings.getExcludePattern()?.pattern())
            settings.setWelcomeSubtitle(null)
            settings.setMusicFileTypes("FLAC Opus")
            settings.setCoverArtQuality(92)
            settings.setFullScan(null)
            settings.setExcludePatternString("new")
            settings.setDatabaseUrl(null)
            settings.save()
            assertNull(settings.getWelcomeSubtitle())
            assertEquals(setOf("flac", "opus"), settings.getMusicFileTypesSet())
            assertEquals(92, settings.getCoverArtQuality())
            assertFalse(settings.getFullScan())
            assertEquals("new", settings.getExcludePattern()?.pattern())
            assertTrue(settings.getSettingsChanged() > 0)
            assertEquals("before", config.getProperty("WelcomeSubtitle"))
            assertEquals("jdbc:hsqldb:mem:original", config.databaseUrl)
            val disk = reload(home)
            assertNull(disk.getProperty("WelcomeSubtitle"))
            assertEquals("FLAC Opus", disk.getProperty("MusicFileTypes"))
            assertEquals(disk.databaseUrl, settings.getDatabaseUrl())
        }
    }

    @Test
    fun higherPrioritySettingsRemainEffectiveWhileTheFileGetsTheSavedValues() {
        val home = Files.createDirectory(temp.resolve("priority"))
        val config = RuntimeConfigurationLoader().load(
            arrayOf("--kordinator.home=$home", "--WelcomeTitle=cli"),
            Properties().apply {
                setProperty("WelcomeTitle", "jvm")
                setProperty("CoverArtQuality", "78")
            },
            mapOf("WELCOMETITLE" to "unused", "COVERARTQUALITY" to "70", "DOWNLOADBITRATELIMIT" to "12"),
            Properties().apply { setProperty("MusicFileTypes", "wav") },
        )
        val root = RuntimeCompositionRoot(config)
        root.lifecycleRegistry.use {
            root.createPersistenceGraph(mock(DataSource::class.java))
            val settings = root.createSettingsService()
            val limiter = settings.getDownloadBitrateLimiter()
            settings.setWelcomeTitle("saved")
            settings.setMusicFileTypes("flac")
            settings.setCoverArtQuality(93)
            settings.setDownloadBitrateLimit(4)
            settings.save()
            assertEquals("cli", settings.getWelcomeTitle())
            assertEquals(setOf("wav"), settings.getMusicFileTypesSet())
            assertEquals(78, settings.getCoverArtQuality())
            assertEquals(12L, settings.getDownloadBitrateLimit())
            assertSame(limiter, settings.getDownloadBitrateLimiter())
            assertEquals(12 * 1024.0, limiter.rate)
            val disk = reload(home)
            assertEquals("saved", disk.getProperty("WelcomeTitle"))
            assertEquals("flac", disk.getProperty("MusicFileTypes"))
            assertEquals("93", disk.getProperty("CoverArtQuality"))
            assertEquals("4", disk.getProperty("DownloadBitrateLimit"))
        }
    }

    private fun runtime(home: Path) = RuntimeCompositionRoot(
        RuntimeConfiguration(mapOf("kordinator.home" to home.toString())),
    )

    private fun reload(home: Path, vararg args: String) = RuntimeConfigurationLoader().load(
        arrayOf("--kordinator.home=$home", *args), Properties(), emptyMap(), Properties(),
    )
}
