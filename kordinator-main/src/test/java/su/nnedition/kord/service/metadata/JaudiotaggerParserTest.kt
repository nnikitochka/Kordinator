package su.nnedition.kord.service.metadata

import su.nnedition.kord.model.ReleaseDate
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.security.CallerContext
import su.nnedition.kord.service.TagEditService
import su.nnedition.kord.service.TrackTagUpdate
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.*
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.nio.file.Files
import java.nio.file.Path

class JaudiotaggerParserTest {
    @TempDir lateinit var directory: Path

    @Test
    fun writesReadsAndClearsTagsInRealMp3() {
        val source = Path.of("src/test/resources/MEDIAS/Music/_DIR_ Ravel/_DIR_ Ravel - Complete Piano Works/01 - Gaspard de la Nuit - i. Ondine.mp3")
        val copy = Files.copy(source, directory.resolve("track.MP3"))
        val folders = mock(MediaFolderService::class.java)
        `when`(folders.getMusicFolderById(7)).thenReturn(MusicFolder(7, directory, "Test", MusicFolder.Type.MEDIA, true, null))
        val parser = JaudiotaggerParser(folders)
        val file = MediaFile().apply { path = "track.MP3"; folderId = 7 }
        val tags = MetaData().apply {
            artist = " Artist "; albumArtist = " Album Artist "; albumName = " Album "
            title = " Song "; genre = " Rock "; trackNumber = 7; year = 2020
            releaseDate = ReleaseDate(2020); updateReleaseDate = true
        }
        assertTrue(parser.isApplicable(copy))
        parser.setMetaData(file, tags)
        val read = parser.getRawMetaData(copy)
        assertEquals("Artist", read.artist)
        assertEquals("Album Artist", read.albumArtist)
        assertEquals("Album", read.albumName)
        assertEquals("Song", read.title)
        assertEquals("Rock", read.genre)
        assertEquals(7, read.trackNumber)
        assertEquals(2020, read.year)
        tags.trackNumber = null
        tags.year = null
        tags.releaseDate = null
        tags.updateReleaseDate = true
        parser.setMetaData(file, tags)
        val cleared = parser.getRawMetaData(copy)
        assertNull(cleared.trackNumber)
        assertNull(cleared.year)
        assertTrue(parser.isEditingSupported())
        assertEquals(0, parser.getOrder())
    }

    @Test
    fun missingOrInvalidFilesAreRejectedOrHandled() {
        val parser = JaudiotaggerParser(mock(MediaFolderService::class.java))
        val missing = directory.resolve("missing.mp3")
        assertFalse(parser.isApplicable(missing))
        assertFalse(JaudiotaggerParser.isImageAvailable(missing))
        assertNull(parser.getRawMetaData(missing).title)
        val unsupported = Files.createFile(directory.resolve("sample.txt"))
        assertFalse(parser.isApplicable(unsupported))
    }

    @Test
    fun rawAlbumArtistIsKeptSeparateFromParserFallback() {
        val source = Path.of("src/test/resources/MEDIAS/Music/_DIR_ Ravel/_DIR_ Ravel - Complete Piano Works/01 - Gaspard de la Nuit - i. Ondine.mp3")
        val copy = Files.copy(source, directory.resolve("without-album-artist.mp3"))
        val audio = AudioFileIO.read(copy.toFile())
        val tag = audio.tagOrCreateAndSetDefault
        tag.deleteField(FieldKey.ALBUM_ARTIST)
        tag.setField(FieldKey.ARTIST, "Solo Artist")
        audio.commit()
        val parser = JaudiotaggerParser(mock(MediaFolderService::class.java))

        val raw = parser.getRawMetaData(copy)
        assertEquals("Solo Artist", raw.artist)
        assertNull(raw.albumArtist)
        assertEquals("Solo Artist", parser.getMetaData(copy).albumArtist)
    }

    @Test
    fun preservesRepeatedArtistValuesWhenEditingTitleInMp3FlacAndOgg() {
        val sources = listOf(
            "src/test/resources/MEDIAS/Music/_DIR_ Ravel/_DIR_ Ravel - Complete Piano Works/01 - Gaspard de la Nuit - i. Ondine.mp3",
            "src/test/resources/MEDIAS/Music3/TestAlbum/01 - Aria.flac",
            "src/test/resources/MEDIAS/Music/_DIR_ Ravel/_DIR_ Ravel - Chamber Music With Voice/01 - Sonata Violin & Cello I. Allegro.ogg",
        )
        val folders = mock(MediaFolderService::class.java)
        val folder = MusicFolder(7, directory, "Test", MusicFolder.Type.MEDIA, true, null)
        `when`(folders.getMusicFolderById(7)).thenReturn(folder)
        val files = mock(MediaFileService::class.java)
        val parser = JaudiotaggerParser(folders)
        val editor = TagEditService(MetaDataParserFactory(mutableListOf(parser)), files, folders)
        val caller = CallerContext("editor", emptySet(), setOf(7), true)

        sources.forEachIndexed { index, source ->
            val copy = Files.copy(Path.of(source), directory.resolve("multi-artist-$index.${source.substringAfterLast('.')}"))
            val audio = AudioFileIO.read(copy.toFile())
            val tag = audio.tagOrCreateAndSetDefault
            tag.deleteField(FieldKey.ARTIST)
            tag.addField(FieldKey.ARTIST, "First Artist")
            tag.addField(FieldKey.ARTIST, "Guest; with punctuation")
            audio.commit()

            val metadata = parser.getRawMetaData(copy)
            assertEquals(listOf("First Artist", "Guest; with punctuation"), metadata.artists, source)
            assertEquals("First Artist", metadata.artist, source)

            val file = MediaFile().apply {
                id = index
                folderId = 7
                path = copy.fileName.toString()
                artist = metadata.artist
                albumName = metadata.albumName
                title = metadata.title
                genre = metadata.genre
                trackNumber = metadata.trackNumber
                mediaType = MediaFile.MediaType.MUSIC
            }
            `when`(files.getMediaFile(index)).thenReturn(file)
            `when`(files.getParentOf(file)).thenReturn(MediaFile())
            val update = TrackTagUpdate(index, null, null, null, "New title", null, null, fields = setOf("title"))
            assertEquals("UPDATED", editor.setTags(update, caller), source)
            val edited = parser.getRawMetaData(copy)
            assertEquals("New title", edited.title, source)
            assertEquals(metadata.artists, edited.artists, source)
        }
    }
}
