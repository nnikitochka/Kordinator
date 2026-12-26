
package su.nnedition.kord.service.search;

import su.nnedition.kord.domain.MusicFolder;
import su.nnedition.kord.domain.MusicFolder.Type;
import su.nnedition.kord.domain.SearchCriteria;
import su.nnedition.kord.domain.SearchResult;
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

/*
 * Тесты, относящиеся к #1142.
 * Фильтр неправильно применяется при анализе запроса.
 *
 * Эта проблема решается попутно
 * в процессе усиления реализации Analyzer.
 */
public class SearchServiceStartWithStopwardsTestCase extends AbstractKordinatorHomeTest {

    private List<MusicFolder> musicFolders;

    @Override
    public List<MusicFolder> getMusicFolders() {
        if (musicFolders == null || musicFolders.isEmpty()) {
            musicFolders = new ArrayList<>();
            Path musicDir = MusicFolderTestData.resolveBaseMediaPath().resolve("Search").resolve("StartWithStopwards");
            musicFolders.add(new MusicFolder(1, musicDir, "accessible", Type.MEDIA, true, Instant.now()));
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
    public void testStartWithStopwards() {

        List<MusicFolder> folders = getMusicFolders();

        final SearchCriteria criteria = new SearchCriteria();
        criteria.setCount(Integer.MAX_VALUE);
        criteria.setOffset(0);

        criteria.setQuery("will");
        SearchResult result = searchService.search(criteria, folders, IndexType.ARTIST_ID3);
        // Совпадение будет найдено, поскольку определено стоп-слово Kordinator (#1235)
        Assert.assertEquals("Williams hit by \"will\" ", 1, result.getTotalHits());

        criteria.setQuery("the");
        result = searchService.search(criteria, folders, IndexType.SONG);
        // XXX 3.x -> 8.x : Фильтр корректно применяется ко входным данным (стоп-слова)
        Assert.assertEquals("Theater hit by \"the\" ", 0, result.getTotalHits());

        criteria.setQuery("willi");
        result = searchService.search(criteria, folders, IndexType.ARTIST_ID3);
        // XXX 3.x -> 8.x : Обычное совпадение по началу строки
        Assert.assertEquals("Williams hit by \"Williams\" ", 1, result.getTotalHits());

        criteria.setQuery("thea");
        result = searchService.search(criteria, folders, IndexType.SONG);
        // XXX 3.x -> 8.x : Обычное совпадение по началу строки
        Assert.assertEquals("Theater hit by \"thea\" ", 1, result.getTotalHits());

    }

}
