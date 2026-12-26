
package su.nnedition.kord.service.search;

import su.nnedition.kord.domain.MediaFile;
import su.nnedition.kord.domain.MusicFolder;
import su.nnedition.kord.domain.MusicFolder.Type;
import su.nnedition.kord.domain.RandomSearchCriteria;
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
import java.util.function.Function;

/*
 * Тесты, демонстрирующие, какие строки и символы допустимы в поле жанра.
 */
public class SearchServiceSpecialGenreTestCase extends AbstractKordinatorHomeTest {

    private List<MusicFolder> musicFolders;

    @Override
    public List<MusicFolder> getMusicFolders() {
        if (musicFolders == null || musicFolders.isEmpty()) {
            musicFolders = new ArrayList<>();
            Path musicDir = MusicFolderTestData.resolveBaseMediaPath().resolve("Search").resolve("SpecialGenre");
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

    /*
     * В каталоге
     * src/test/resources/MEDIAS/Search/SpecialGenre/ARTIST1/ALBUM_A находится 19 файлов.
     * В FILE01–FILE16 специальные строки синтаксиса Lucene сохранены
     * в качестве значений тега Genre.
     *
     * Прежняя реализация не позволяет искать все эти жанры.
     * (Строго говоря, поле жанра не создаётся при построении индекса.)
     *
     * // XXX 3.x -> 8.x : Обработка выполняется более строго.
     *
     *  - В индексе сохраняются значения, которые можно сопоставить с БД.
     *  - Поиск возможен и по понятному пользователю значению (значению тега файла).
     *  - Однако для скобок есть исключение.
     */
    @Test
    public void testQueryEscapeRequires() {

        Function<String, RandomSearchCriteria> simpleStringCriteria = s ->
            new RandomSearchCriteria(Integer.MAX_VALUE, // count
                s, // genre,
                null, // fromYear
                null, // toYear
                getMusicFolders() // musicFolders
        );

        List<MediaFile> songs = searchService.getRandomSongs(simpleStringCriteria.apply("+"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals("+", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 1", songs.get(0).getTitle());

        songs = searchService.getRandomSongs(simpleStringCriteria.apply("-"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals("-", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 2", songs.get(0).getTitle());

        songs = searchService.getRandomSongs(simpleStringCriteria.apply("&&"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals("&&", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 3", songs.get(0).getTitle());

        songs = searchService.getRandomSongs(simpleStringCriteria.apply("||"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals("||", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 4", songs.get(0).getTitle());

        /*
         * // XXX 3.x -> 8.x : Круглые скобки ()
         *
         * Lucene умеет их обрабатывать.
         * Однако скобки специально разбираются до создания индекса.
         *
         * Эта строка никогда не сохраняется в индексе.
         * Это единственное исключение.
         */
        songs = searchService.getRandomSongs(simpleStringCriteria.apply(" ("));// Пробел и скобка
        Assert.assertEquals(0, songs.size());

        songs = searchService.getRandomSongs(simpleStringCriteria.apply(")"));
        Assert.assertEquals(0, songs.size());

        /*
         * // XXX 3.x -> 8.x : Скобки {}[]
         *
         * Lucene умеет их обрабатывать.
         * Однако скобки специально разбираются до создания индекса.
         *
         * Решение — фильтр, выполняющий обратное преобразование
         * входных значений при поиске.
         * В результате значения, сохранённые в файле, можно найти.
         *
         * @see AnalyzerFactory
         *
         * >>>>>
         */
        songs = searchService.getRandomSongs(simpleStringCriteria.apply("{}"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        /*
         * Это результат работы парсера тегов и доменное значение.
         * Оно отличается от значения тега в файле.
         */
        Assert.assertEquals("{ }", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 7", songs.get(0).getTitle());
        songs = searchService.getRandomSongs(simpleStringCriteria.apply("{ }"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals("Query Escape Requires 7", songs.get(0).getTitle());

        songs = searchService.getRandomSongs(simpleStringCriteria.apply("[]"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        /*
         * Это результат работы парсера тегов и доменное значение.
         * Оно отличается от значения тега в файле.
         */
        Assert.assertEquals("[ ]", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 8", songs.get(0).getTitle());
        songs = searchService.getRandomSongs(simpleStringCriteria.apply("[ ]"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals("Query Escape Requires 8", songs.get(0).getTitle());
        // <<<<<

        songs = searchService.getRandomSongs(simpleStringCriteria.apply("^"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals("^", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 9", songs.get(0).getTitle());

        songs = searchService.getRandomSongs(simpleStringCriteria.apply("\""));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals("\"", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 10", songs.get(0).getTitle());

        songs = searchService.getRandomSongs(simpleStringCriteria.apply("~"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals("~", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 11", songs.get(0).getTitle());

        songs = searchService.getRandomSongs(simpleStringCriteria.apply("*"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals("*", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 12", songs.get(0).getTitle());

        songs = searchService.getRandomSongs(simpleStringCriteria.apply("?"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals("?", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 13", songs.get(0).getTitle());

        songs = searchService.getRandomSongs(simpleStringCriteria.apply(":"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals(":", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 14", songs.get(0).getTitle());

        songs = searchService.getRandomSongs(simpleStringCriteria.apply("\\"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals("\\", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 15", songs.get(0).getTitle());

        songs = searchService.getRandomSongs(simpleStringCriteria.apply("/"));
        Assert.assertEquals(1, songs.size());// XXX 3.x -> 8.x : Доступно для поиска
        Assert.assertEquals("/", songs.get(0).getGenre());
        Assert.assertEquals("Query Escape Requires 16", songs.get(0).getTitle());

    }

    /*
     * Jaudiotagger особым образом обрабатывает скобки (FILE17).
     * XXX 3.x -> 8.x : Правила поиска по жанрам стали естественнее.
     */
    @Test
    public void testBrackets() {

        Function<String, RandomSearchCriteria> simpleStringCriteria = s ->
            new RandomSearchCriteria(Integer.MAX_VALUE, // count
                s, // genre,
                null, // fromYear
                null, // toYear
                getMusicFolders() // musicFolders
        );

        // -(GENRE)- записан как жанр FILE17.

        /*
         * Поиск по строке жанра, записанной в файле.
         *
         * Значение, сохранённое в индексе, отличается от прежней реализации.
         * Доменное значение остаётся без изменений.
         */
        List<MediaFile> songs = searchService.getRandomSongs(simpleStringCriteria.apply("-(GENRE)-"));
        Assert.assertEquals(1, songs.size());
        Assert.assertEquals("-GENRE -", songs.get(0).getGenre());
        Assert.assertEquals("Consistency with Tag Parser 1", songs.get(0).getTitle());

        /*
         * Поиск по доменному значению.
         */
        songs = searchService.getRandomSongs(simpleStringCriteria.apply("-GENRE -"));
        Assert.assertEquals(1, songs.size());
        Assert.assertEquals("-GENRE -", songs.get(0).getGenre());
        Assert.assertEquals("Consistency with Tag Parser 1", songs.get(0).getTitle());

        /*
         * Прежний поиск по жанрам
         */
        songs = searchService.getRandomSongs(simpleStringCriteria.apply(" genre"));
        // Избыточно строгие особые правила разбора удалены.
        Assert.assertEquals(0, songs.size());

    }

    /*
     * Jaudiotagger особым образом обрабатывает числовые значения (FILE18).
     */
    @Test
    public void testNumericMapping() {

        List<MusicFolder> folders = getMusicFolders();

        RandomSearchCriteria criteria = new RandomSearchCriteria(Integer.MAX_VALUE, // count
                "Rock", // genre,
                null, // fromYear
                null, // toYear
                folders // musicFolders
        );

        List<MediaFile> songs = searchService.getRandomSongs(criteria);
        Assert.assertEquals(1, songs.size());
        Assert.assertEquals("Numeric mapping specification of genre 1", songs.get(0).getTitle());

        // В файле записано значение 17
        Assert.assertEquals("Rock", songs.get(0).getGenre());

    }

    /*
     * Другие специальные строки. (FILE19)
     *
     * {'“『【【】】[︴○◎@ $〒→+]ＦＵＬＬ－ＷＩＤＴＨCæsar's
     *
     * Прежняя реализация сохраняет с анализом,
     * поэтому доступные для поиска символы отличаются.
     *
     */
    @Test
    public void testOthers() {

        Function<String, RandomSearchCriteria> simpleStringCriteria = s ->
            new RandomSearchCriteria(Integer.MAX_VALUE, // count
                s, // genre,
                null, // fromYear
                null, // toYear
                getMusicFolders() // musicFolders
        );

        // XXX 3.x -> 8.x : Обработка выполняется более строго.
        List<MediaFile> songs = searchService
                .getRandomSongs(simpleStringCriteria.apply("{'“『【【】】[︴○◎@ $〒→+]ＦＵＬＬ－ＷＩＤＴＨCæsar's"));
        Assert.assertEquals(1, songs.size());
        Assert.assertEquals(1, songs.size());
        Assert.assertEquals("Other special strings 1", songs.get(0).getTitle());
        Assert.assertEquals("{'“『【【】】[︴○◎@ $〒→+]ＦＵＬＬ－ＷＩＤＴＨCæsar's", songs.get(0).getGenre());

        /*
         * Прежняя реализация сохраняла "widthcaesar" по своим правилам.
         * Прежнее правило отброшено.
         */
        songs = searchService.getRandomSongs(simpleStringCriteria.apply("widthcaesar"));
        Assert.assertEquals(0, songs.size());

    }
}
