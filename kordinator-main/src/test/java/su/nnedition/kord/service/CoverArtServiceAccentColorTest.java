package su.nnedition.kord.service;

import su.nnedition.kord.domain.CoverArt;
import su.nnedition.kord.domain.CoverArt.EntityType;
import su.nnedition.kord.runtime.DaoGraph;
import su.nnedition.kord.runtime.RuntimeDatabaseRule;
import org.junit.After;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Проверяет извлечение доминирующего (акцентного) цвета из обложки
 * при операции upsert и его сохранение в базе данных.
 */
public class CoverArtServiceAccentColorTest {

    @ClassRule
    public static final RuntimeDatabaseRule database = new RuntimeDatabaseRule();

    private static final int ENTITY_ID = 987654;

    private CoverArtService coverArtService;

    private DaoGraph daoGraph;

    @Before
    public void cleanCoverArt() {
        daoGraph = database.getPersistence().getDaos();
        coverArtService = database.getRuntime().createCoverArtService(daoGraph.getCoverArtDao());
        daoGraph.getCoverArtDao().delete(EntityType.MEDIA_FILE, ENTITY_ID);
    }

    @After
    public void removeCoverArt() {
        daoGraph.getCoverArtDao().delete(EntityType.MEDIA_FILE, ENTITY_ID);
    }

    private static String coverPath() throws Exception {
        return java.nio.file.Paths.get(CoverArtServiceAccentColorTest.class.getResource(
                "/MEDIAS/Music/_DIR_ Sixteen Horsepower/_DIR_ Sackcloth 'n' Ashes/cover.jpg").toURI()).toString();
    }

    @Test
    public void testAccentColorComputedAndPersisted() throws Exception {
        String coverPath = coverPath();

        CoverArt art = new CoverArt(ENTITY_ID, EntityType.MEDIA_FILE, coverPath, null, false);
        coverArtService.upsert(art);

        // Доминирующий цвет этой обложки известен и однозначно определён.
        assertEquals("#A58866", art.getAccentColor());

        // Цвет можно прочитать через сервис и непосредственно из базы данных.
        assertEquals("#A58866", coverArtService.getAccentColor(EntityType.MEDIA_FILE, ENTITY_ID));
        CoverArt stored = daoGraph.getCoverArtDao().get(EntityType.MEDIA_FILE, ENTITY_ID);
        assertNotNull(stored);
        assertEquals("#A58866", stored.getAccentColor());
    }

    @Test
    public void testAccentColorReusedWhenImageUnchanged() throws Exception {
        String coverPath = coverPath();

        CoverArt art = new CoverArt(ENTITY_ID, EntityType.MEDIA_FILE, coverPath, null, false);
        coverArtService.upsert(art);
        assertEquals("#A58866", art.getAccentColor());

        // Повторный upsert того же изображения должен сохранить записанный цвет.
        CoverArt art2 = new CoverArt(ENTITY_ID, EntityType.MEDIA_FILE, coverPath, null, false);
        coverArtService.upsert(art2);
        assertEquals("#A58866", art2.getAccentColor());
    }

    @Test
    public void testBackfillComputesColorForLegacyRows() throws Exception {
        String coverPath = coverPath();

        // Имитируем запись обложки, сохранённую до появления акцентного цвета:
        // Вставляем её напрямую через DAO, минуя вычисление на уровне сервиса.
        CoverArt art = new CoverArt(ENTITY_ID, EntityType.MEDIA_FILE, coverPath, null, false);
        daoGraph.getCoverArtDao().upsert(art);
        CoverArt stored = daoGraph.getCoverArtDao().get(EntityType.MEDIA_FILE, ENTITY_ID);
        assertNotNull(stored);
        assertNull("pre-existing row must have no accent color", stored.getAccentColor());

        int updated = coverArtService.backfillAccentColors();
        assertTrue("backfill should update the seeded row", updated >= 1);
        assertEquals("#A58866", coverArtService.getAccentColor(EntityType.MEDIA_FILE, ENTITY_ID));
        stored = daoGraph.getCoverArtDao().get(EntityType.MEDIA_FILE, ENTITY_ID);
        assertNotNull(stored);
        assertEquals("#A58866", stored.getAccentColor());
    }
}
