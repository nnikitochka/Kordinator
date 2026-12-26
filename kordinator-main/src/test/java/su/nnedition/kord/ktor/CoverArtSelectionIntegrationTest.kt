package su.nnedition.kord.ktor

import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.images.ArtworkFactory
import org.jaudiotagger.tag.reference.PictureTypes
import org.junit.jupiter.api.io.TempDir
import su.nnedition.kord.dao.library.LibraryScanDao
import su.nnedition.kord.domain.CoverArtSource
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.service.library.scan.LibraryScanService
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CoverArtSelectionIntegrationTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun artworkAndDirectoryMetadataRespectTheSameSourcePriorityAndMasks() {
        val music = Files.createDirectory(home.resolve("music"))
        val album = Files.createDirectory(music.resolve("Album"))
        val track = album.resolve("track.mp3")
        requireNotNull(javaClass.getResourceAsStream("/MEDIAS/piano.mp3")).use { Files.copy(it, track) }
        val embedded = png(0xff0000)
        val external = png(0x0000ff)
        Files.write(album.resolve("custom.png"), external)
        val audio = AudioFileIO.read(track.toFile())
        audio.tagOrCreateAndSetDefault.setField(ArtworkFactory.getNew().apply {
            binaryData = embedded
            mimeType = "image/png"
            pictureType = PictureTypes.DEFAULT_ID
            setImageFromData()
        })
        audio.commit()

        ApiRuntimeFixture(home.resolve("runtime"), music, "cover_selection_${home.fileName}").useWithSettingsHome { runtime ->
            val dataSource = runtime.coreDataSource
            KordinatorDatabase.migrate(dataSource)
            val settings = runtime.runtime.createSettingsService().apply { setIndexCreationInterval(-1) }
            val media = createRealMediaServices(runtime)
            val folders = runtime.mediaFolderService
            val folder = folders.getAllMusicFolders().single()
            val scan = LibraryScanService(LibraryScanDao(dataSource), folders, media.mediaFileService, media.mediaScannerService)
            fun scanArtworkPath() = media.mediaFileService.metadata.createMediaFile(Path.of("Album"), folder, null)?.art?.path
            fun httpArtwork() = requireNotNull(scan.artwork(folder.id!!.toLong(), "Album/track.mp3"))

            settings.setCoverArtFileTypes("custom.png")
            for (source in listOf(CoverArtSource.FILE, CoverArtSource.FILE_TAG)) {
                settings.setCoverArtSource(source)
                assertEquals("Album/custom.png", scanArtworkPath())
                assertEquals("image/png", httpArtwork().contentType)
                assertContentEquals(external, httpArtwork().bytes)
            }
            for (source in listOf(CoverArtSource.TAG, CoverArtSource.TAG_FILE)) {
                settings.setCoverArtSource(source)
                assertEquals("Album/track.mp3", scanArtworkPath())
                assertEquals("image/png", httpArtwork().contentType)
                assertContentEquals(embedded, httpArtwork().bytes)
            }
            settings.setCoverArtFileTypes("absent.png")
            settings.setCoverArtSource(CoverArtSource.FILE_TAG)
            assertEquals("Album/track.mp3", scanArtworkPath())
            assertContentEquals(embedded, httpArtwork().bytes)
            settings.setCoverArtSource(CoverArtSource.FILE)
            assertNull(scanArtworkPath())
            assertEquals("image/jpeg", httpArtwork().contentType)
        }
    }

    private fun png(rgb: Int): ByteArray = ByteArrayOutputStream().use { output ->
        val image = BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB)
        image.setRGB(0, 0, rgb)
        ImageIO.write(image, "png", output)
        output.toByteArray()
    }
}
