
package su.nnedition.kord.service.search;

import su.nnedition.kord.domain.MediaFile;
import su.nnedition.kord.domain.MusicFolder;
import su.nnedition.kord.domain.MusicFolder.Type;
import su.nnedition.kord.util.MusicFolderTestData;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/*
 * Тесты, относящиеся к #1139.
 * Проверяется корректность случайной выборки в MusicFolder, содержащем специальные строки.
 *
 * (Поскольку запрос getRandomAlbums состоит только из путей папок,
 * эту проверку легко выполнить.)
 *
 * Этот тест представляет ложный шаблон (FalsePattern) для поиска,
 * но проблемы могут возникать в потоке данных до создания поискового индекса.
 */
public class SearchServiceSpecialPathTestCase extends AbstractKordinatorHomeTest {

    private List<MusicFolder> musicFolders;

    @Override
    public List<MusicFolder> getMusicFolders() {
        if (musicFolders == null || musicFolders.isEmpty()) {
            musicFolders = new ArrayList<>();

            Path musicDir = MusicFolderTestData.resolveBaseMediaPath().resolve("Search").resolve("SpecialPath").resolve("accessible");
            musicFolders.add(new MusicFolder(1, musicDir, "accessible", Type.MEDIA, true, Instant.now()));

            Path music2Dir = MusicFolderTestData.resolveBaseMediaPath().resolve("Search").resolve("SpecialPath").resolve("accessible's");
            musicFolders.add(new MusicFolder(2, music2Dir, "accessible's", Type.MEDIA, true, Instant.now()));

            Path music3Dir = MusicFolderTestData.resolveBaseMediaPath().resolve("Search").resolve("SpecialPath").resolve("accessible+s");
            musicFolders.add(new MusicFolder(3, music3Dir, "accessible+s", Type.MEDIA, true, Instant.now()));
        }
        return musicFolders;
    }

    private static UUID cleanupId = null;

    @Before
    public void setup() {
        UUID id = populateDatabaseOnlyOnce();
        if (id != null) {
            cleanupId = id;
        }
    }

    @AfterClass
    public static void cleanup() {
        AbstractKordinatorHomeTest.cleanup(cleanupId);
        cleanupId = null;
    }

    @Test
    public void testSpecialCharactersInDirName() {

        List<MusicFolder> folders = getMusicFolders();

        // Все песни
        List<MediaFile> randomAlbums = searchService.getRandomAlbums(Integer.MAX_VALUE, folders);
        Assert.assertEquals("ALL Albums ", 3, randomAlbums.size());

        // Папка - accessible
        List<MusicFolder> folder01 = folders.stream()
                .filter(m -> "accessible".equals(m.getName()))
                .collect(Collectors.toList());
        randomAlbums = searchService.getRandomAlbums(Integer.MAX_VALUE, folder01);
        Assert.assertEquals("Albums in \"accessible\" ", 1, randomAlbums.size());

        // Папка - accessible's
        List<MusicFolder> folder02 = folders.stream()
                .filter(m -> "accessible's".equals(m.getName()))
                .collect(Collectors.toList());
        randomAlbums = searchService.getRandomAlbums(Integer.MAX_VALUE, folder02);
        Assert.assertEquals("Albums in \"accessible's\" ", 1, randomAlbums.size());

        // Папка - accessible+s
        List<MusicFolder> folder03 = folders.stream()
                .filter(m -> "accessible+s".equals(m.getName()))
                .collect(Collectors.toList());
        randomAlbums = searchService.getRandomAlbums(Integer.MAX_VALUE, folder03);
        Assert.assertEquals("Albums in \"accessible+s\" ", 1, folder03.size());

    }

}
