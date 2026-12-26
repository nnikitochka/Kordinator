package su.nnedition.kord.service.media;

import org.junit.Test;

import java.nio.file.Paths;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Проверки нормализации путей для {@link MediaFolderService}.
 *
 * @author Sindre Mehus
 */
public class MediaFolderPathTest {

    @Test
    public void testIsFileInFolder() {
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("/music/foo.mp3"), Paths.get("/")));

        assertTrue(MediaFolderService.isFileInFolder(Paths.get("/music/foo.mp3"), Paths.get("/music")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("/music/foo.mp3"), Paths.get("/music/")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("\\music\\foo.mp3"), Paths.get("\\music")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("\\music\\foo.mp3"), Paths.get("\\music\\")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("music/foo.mp3"), Paths.get("music")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("music\\foo.mp3"), Paths.get("music")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("music/foo.mp3"), Paths.get("music/")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("music\\foo.mp3"), Paths.get("music\\")));

        assertFalse(MediaFolderService.isFileInFolder(Paths.get(""), Paths.get("/tmp")));
        assertFalse(MediaFolderService.isFileInFolder(Paths.get("foo.mp3"), Paths.get("/tmp")));
        assertFalse(MediaFolderService.isFileInFolder(Paths.get("/music/foo.mp3"), Paths.get("/tmp")));
        assertFalse(MediaFolderService.isFileInFolder(Paths.get("/music/foo.mp3"), Paths.get("/tmp/music")));
        assertFalse(MediaFolderService.isFileInFolder(Paths.get("music/foo.mp3"), Paths.get("/music")));

        // Проверки идентичности
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("/music/a"), Paths.get("/music/a")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("/music/a"), Paths.get("/music/a/")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("/music/a/"), Paths.get("/music/a/")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("/music/a/"), Paths.get("/music/a")));
        assertFalse(MediaFolderService.isFileInFolder(Paths.get("/music/a2"), Paths.get("/music/a")));
        assertFalse(MediaFolderService.isFileInFolder(Paths.get("/music/a"), Paths.get("/music/a2")));

        // Проверка с избыточными ссылками
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("/music/foo..mp3"), Paths.get("/music")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("/music/foo.."), Paths.get("/music")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("/music/foo.../"), Paths.get("/music")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("/music/foo/.."), Paths.get("/music")));
        assertFalse(MediaFolderService.isFileInFolder(Paths.get("../music/foo"), Paths.get("/music")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("/../music/foo"), Paths.get("/music")));
        assertFalse(MediaFolderService.isFileInFolder(Paths.get("/music/../foo"), Paths.get("/music")));
        assertFalse(MediaFolderService.isFileInFolder(Paths.get("/music/../bar/../foo"), Paths.get("/music")));
        assertTrue(MediaFolderService.isFileInFolder(Paths.get("/music\\foo\\.."), Paths.get("/music")));
        assertFalse(MediaFolderService.isFileInFolder(Paths.get("..\\music/foo"), Paths.get("/music")));
        assertFalse(MediaFolderService.isFileInFolder(Paths.get("/music\\../foo"), Paths.get("/music")));
        assertFalse(MediaFolderService.isFileInFolder(Paths.get("/music/..\\bar/../foo"), Paths.get("/music")));
    }
}
