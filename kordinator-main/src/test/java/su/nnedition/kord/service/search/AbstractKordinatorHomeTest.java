package su.nnedition.kord.service.search;

import su.nnedition.kord.api.ScanningTestUtils;
import su.nnedition.kord.domain.MusicFolder;
import su.nnedition.kord.service.media.MediaFolderService;
import su.nnedition.kord.service.media.MediaScannerService;
import su.nnedition.kord.runtime.DaoGraph;
import su.nnedition.kord.runtime.MediaRuntimeFixture;
import su.nnedition.kord.runtime.RuntimeDatabaseRule;
import su.nnedition.kord.service.SearchService;
import su.nnedition.kord.util.MusicFolderTestData;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/*
 * Абстрактный класс для сканирования MusicFolder.
 */
public abstract class AbstractKordinatorHomeTest {

    @ClassRule
    public static final RuntimeDatabaseRule database = new RuntimeDatabaseRule();

    /*
     * В настоящее время Maven выполняет тестовые классы последовательно,
     * поэтому этот класс может хранить состояние.
     * При параллельном выполнении подклассы должны переопределить это поведение.
     */
    private static AtomicBoolean dataBasePopulated = new AtomicBoolean();

    // См. выше.
    private static AtomicBoolean dataBaseReady = new AtomicBoolean();

    protected MediaScannerService mediaScannerService;

    protected MediaFolderService mediaFolderService;
    protected DaoGraph daoGraph;
    protected SearchService searchService;
    protected IndexManager indexManager;

    @Before
    public void setUpMediaServices() {
        MediaRuntimeFixture media = new MediaRuntimeFixture(database);
        mediaScannerService = media.getScanner();
        mediaFolderService = media.getMediaFolders();
        daoGraph = media.getDaos();
        searchService = media.getSearch();
        indexManager = media.getIndex();
    }

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    public AtomicBoolean dataBasePopulated() {
        return dataBasePopulated;
    }

    public AtomicBoolean dataBaseReady() {
        return dataBaseReady;
    }

    public List<MusicFolder> getMusicFolders() {
        return MusicFolderTestData.getTestMusicFolders();
    }

    public static MediaFolderService cleanupMediaFolderService;

    public final UUID populateDatabaseOnlyOnce() {
        UUID id = null;
        if (!dataBasePopulated().get()) {
            dataBasePopulated().set(true);
            cleanupMediaFolderService = mediaFolderService;
            // Ждём завершения предыдущего сканирования при запуске
            while (mediaScannerService.isScanning()) {
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    e.printStackTrace();
                }
            }

            id = ScanningTestUtils.before(getMusicFolders(), mediaFolderService, mediaScannerService);

            dataBaseReady().set(true);
        } else {
            while (!dataBaseReady().get()) {
                try {
                    // Следующий тестовый метод ждёт при чтении данных БД.
                    for (int i = 0; i < 10; i++) {
                        Thread.sleep(100);
                    }
                } catch (InterruptedException e) {
                    e.printStackTrace();
                }
            }
        }

        return id;
    }

    public static void cleanup(UUID id) {
        if (id != null) {
            ScanningTestUtils.after(id, cleanupMediaFolderService);
        }
    }
}
