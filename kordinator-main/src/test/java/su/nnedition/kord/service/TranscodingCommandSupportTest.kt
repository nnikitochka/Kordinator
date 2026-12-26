package su.nnedition.kord.service

import su.nnedition.kord.service.transcoding.TranscodingTools
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assumptions.assumeTrue
import su.nnedition.kord.service.transcoding.TranscodingService

class TranscodingCommandSupportTest {
    @Test
    fun substitutesCommandVariablesAndLeavesUnprovidedVariablesIntact(@TempDir home: Path) {
        val command = TranscodingTools(home.resolve("transcode")).command(
            "transcoder -i %s -title %t -rate %b",
            mapOf("%s" to "/music/track.flac", "%t" to "First Track", "%b" to null),
        )

        assertEquals(
            listOf("transcoder", "-i", "/music/track.flac", "-title", "First Track", "-rate", "%b"),
            command.command(),
        )
    }

    @Test
    fun identicalToolNamesUseSeparateCachesAndFallBackToPath(@TempDir home: Path) {
        val systemTool = Path.of("/bin/echo")
        assumeTrue(Files.isExecutable(systemTool))
        fun installed(name: String): TranscodingTools {
            val tools = TranscodingTools(home.resolve(name))
            Files.createSymbolicLink(tools.directory.resolve("echo"), systemTool)
            return tools
        }
        val first = installed("first server")
        val second = installed("second server")
        for (tools in listOf(first, second, first)) {
            val command = tools.command("echo %s", mapOf("%s" to "a b"))
            assertEquals(listOf(tools.directory.resolve("echo").toString(), "a b"), command.command())
        }
        val third = TranscodingTools(home.resolve("empty"))
        assertEquals("echo", third.command("echo", emptyMap()).command().first())
    }

    @Test
    fun computesVideoDimensionsWithoutUpscalingAndPreservesAspectRatio() {
        assertEquals(640 to 360, TranscodingService.getSuitableVideoSize(1920, 1080, 800).let { it.width to it.height })
        assertEquals(320 to 240, TranscodingService.getSuitableVideoSize(320, 240, 800).let { it.width to it.height })
        assertEquals(1280 to 720, TranscodingService.getSuitableVideoSize(null, null, 5000).let { it.width to it.height })
    }

    @Test
    fun mapsVideoLimitsToAudioAndAverageBitRates() {
        assertEquals(64, TranscodingService.getSuitableAudioBitRate(1199))
        assertEquals(96, TranscodingService.getSuitableAudioBitRate(1200))
        assertEquals(128, TranscodingService.getSuitableAudioBitRate(5000))
        assertEquals(365, TranscodingService.getAverageVideoBitRate(400))
        assertEquals(900, TranscodingService.getAverageVideoBitRate(1000))
    }
}
