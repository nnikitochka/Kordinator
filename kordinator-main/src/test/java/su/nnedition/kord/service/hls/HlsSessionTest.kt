package su.nnedition.kord.service.hls

import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.io.TranscodeInputStream
import su.nnedition.kord.service.transcoding.TranscodingService
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.ArgumentMatchers.*
import org.mockito.Mockito.*
import java.nio.file.Files
import java.nio.file.Path

class HlsSessionTest {
    @TempDir lateinit var home: Path

    @Test
    fun returnsSegmentFromShortLivedProcessAndDeletesCacheOnShutdown() {
        val key = HlsSession.Key(7, "player", 800, "640x360", 10, null)
        assertEquals(key, HlsSession.Key(7, "player", 800, "640x360", 10, null))
        assertEquals(key.id(), HlsSession.Key(7, "player", 800, "640x360", 10, null).id())
        val media = MediaFile()
        val transcoding = mock(TranscodingService::class.java)
        val parameters = TranscodingService.Parameters(media, null)
        `when`(transcoding.getParameters(eq(media) ?: media, isNull(), eq(800), eq("ts") ?: "ts", any())).thenReturn(parameters)
        `when`(transcoding.getTranscodedInputStream(parameters)).thenAnswer {
            val directory = home.resolve("hls").resolve(key.id())
            Files.createDirectories(directory)
            Files.writeString(directory.resolve("3.ts"), "segment")
            val stream = TranscodeInputStream(ProcessBuilder("/bin/sh", "-c", "exit 0"), null, null)
            stream.process!!.waitFor()
            stream
        }
        val session = HlsSession(key, media, transcoding, home.resolve("hls"))
        val segment = session.waitForSegment(3, 1000)!!
        assertEquals("segment", Files.readString(segment))
        assertEquals(segment, session.waitForSegment(3, 1000))
        verify(transcoding, times(1)).getTranscodedInputStream(parameters)
        session.destroySession()
        assertFalse(Files.exists(segment.parent))
    }

    @Test
    fun identicalSessionKeysOnlyReadAndClearTheirOwnSegments() {
        val key = HlsSession.Key(7, "player", 800, "640x360", 10, null)
        val transcoding = mock(TranscodingService::class.java)
        fun cached(server: String): HlsSession {
            val root = home.resolve(server).resolve("hls")
            val directory = Files.createDirectories(root.resolve(key.id()))
            Files.writeString(directory.resolve("0.ts"), server)
            return HlsSession(key, MediaFile(), transcoding, root)
        }
        val first = cached("one")
        val second = cached("two")
        try {
            val segment = requireNotNull(first.waitForSegment(0, 1000))
            assertEquals("one", Files.readString(segment))
            first.destroySession()
            assertFalse(Files.exists(segment.parent))
            assertEquals("two", Files.readString(requireNotNull(second.waitForSegment(0, 1000))))
            verifyNoInteractions(transcoding)
        } finally {
            first.destroySession()
            second.destroySession()
        }
    }
}
