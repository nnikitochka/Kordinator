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
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import su.nnedition.kord.service.media.MediaFileService

class RuntimeSettingsOwnershipTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun opensAndPersistsOnlyTheOwnedHomeWithTwoConcurrentRuntimeLifetimes() {
        val firstHome = temp.resolve("first")
        val secondHome = temp.resolve("второй сервер")
        val unrelatedHome = temp.resolve("unrelated")
        val oldHome = System.setProperty("kordinator.home", unrelatedHome.toString())
        val first = runtime(firstHome)
        val second = runtime(secondHome)
        val firstSource = mock(DataSource::class.java)
        val secondSource = mock(DataSource::class.java)
        try {
            assertFalse(Files.exists(firstHome))
            assertFalse(Files.exists(secondHome))
            first.createPersistenceGraph(firstSource)
            second.createPersistenceGraph(secondSource)
            assertFalse(Files.exists(firstHome))
            assertFalse(Files.exists(secondHome))

            val firstProperties = first.createConfigurationPropertiesService()
            assertSame(firstProperties, first.createConfigurationPropertiesService())
            assertTrue(Files.isRegularFile(firstHome.resolve("kordinator.properties")))
            assertFalse(Files.exists(secondHome))

            val secondSettings = second.createSettingsService()
            val secondProperties = second.createConfigurationPropertiesService()
            assertNotSame(firstProperties, secondProperties)
            assertSame(secondSettings, second.createSettingsService())
            assertSame(secondProperties, second.createConfigurationPropertiesService())
            assertTrue(Files.isRegularFile(secondHome.resolve("kordinator.properties")))

            val firstSettings = first.createSettingsService()
            assertSame(firstSettings, first.createSettingsService())
            assertEquals(firstHome, firstSettings.buildSpelContext()["KORDINATOR_HOME"])
            assertEquals(secondHome, secondSettings.buildSpelContext()["KORDINATOR_HOME"])
            assertEquals(firstHome.resolve("kordinator.log").toString(), firstSettings.getLogFile())
            assertEquals(secondHome.resolve("kordinator.log").toString(), secondSettings.getLogFile())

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
            assertEquals("second title", reload(secondHome).getProperty("WelcomeTitle"))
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
    fun onlyTheDefaultDatabaseUrlIsBuiltIn() {
        val home = temp.resolve("server")
        val root = RuntimeCompositionRoot(reload(home))
        root.lifecycleRegistry.use {
            root.createPersistenceGraph(mock(DataSource::class.java))
            val settings = root.createSettingsService()
            assertTrue(settings.usesBuiltInDatabase())
            val url = root.configuration.databaseUrl
            val customUrl = url.substringBefore(';') + ";" + url.substringAfter(";hsqldb.applog=0;")
            settings.setDatabaseUrl(customUrl)
            assertFalse(settings.usesBuiltInDatabase())
            settings.resetDatabaseToDefault()
            assertTrue(settings.usesBuiltInDatabase())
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

    @Test
    fun metadataAndCaptionsUseTheToolsFromEachRuntime() {
        assumeTrue(Files.isExecutable(Path.of("/bin/sh")))
        val first = runtime(temp.resolve("first server"))
        val second = runtime(temp.resolve("second server"))
        first.lifecycleRegistry.use {
            second.lifecycleRegistry.use {
                for ((server, name) in listOf(first to "first", second to "second")) {
                    server.createPersistenceGraph(mock(DataSource::class.java))
                    val tools = Files.createDirectories(server.configuration.kordinatorHome.resolve("transcode"))
                    val probe = Files.writeString(
                        tools.resolve("ffprobe"),
                        "#!/bin/sh\necho '{\"format\":{\"tags\":{\"title\":\"$name\"}}}'\n",
                    )
                    val encoder = Files.writeString(
                        tools.resolve("ffmpeg"),
                        "#!/bin/sh\nprintf '$name:%s:%s:%s' \"$1\" \"$2\" \"$3\"\n",
                    )
                    assertTrue(probe.toFile().setExecutable(true))
                    assertTrue(encoder.toFile().setExecutable(true))
                    val input = temp.resolve("track with spaces.mp4")
                    assertEquals(name, server.createFFmpegParser().getRawMetaData(input).title)
                    val settings = server.createSettingsService()
                    settings.setSubtitlesExtractionCommand("ffmpeg %s %i %f")
                    val captions = server.createCaptionService(
                        mock(MediaFileService::class.java), server.createMediaFolderService(),
                        settings, server.createMetaDataParserFactory(),
                    )
                    val result = captions.openConverted(input, "3", "vtt").bufferedReader().use { it.readText() }
                    assertEquals("$name:$input:3:webvtt", result)
                }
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
