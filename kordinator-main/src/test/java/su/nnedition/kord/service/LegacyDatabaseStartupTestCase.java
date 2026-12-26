package su.nnedition.kord.service;

import su.nnedition.kord.runtime.RuntimeConfiguration;
import su.nnedition.kord.runtime.RuntimeCompositionRoot;
import su.nnedition.kord.runtime.RuntimeConfigurationLoader;
import su.nnedition.kord.util.EmbeddedTestCategory;
import su.nnedition.kord.util.FileUtils;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

@Category(EmbeddedTestCategory.class)
public class LegacyDatabaseStartupTestCase {

    @Rule
    public final TemporaryFolder home = new TemporaryFolder();

    @Test
    public void testStartup() throws Exception {
        Path dbDirectory = home.getRoot().toPath().resolve("db");
        FileUtils.copyRecursively(LegacyDatabaseStartupTestCase.class.getResource("/db/pre-liquibase/db"), dbDirectory);

        // Фикстура использует базовое имя базы данных, существовавшее до переименования в Kordinator.
        Properties properties = new Properties();
        properties.setProperty("kordinator.home", home.getRoot().getAbsolutePath());
        properties.setProperty(RuntimeConfiguration.DATABASE_URL_KEY,
                "jdbc:hsqldb:file:" + dbDirectory.resolve("libresonic") + ";shutdown=true");
        properties.setProperty(RuntimeConfiguration.DATABASE_USERNAME_KEY, "sa");
        properties.setProperty(RuntimeConfiguration.DATABASE_PASSWORD_KEY, "");

        RuntimeCompositionRoot runtime = new RuntimeCompositionRoot(new RuntimeConfigurationLoader()
                .load(new String[0], properties, Map.of(), null, Map.of()));
        try (var lifecycle = runtime.getLifecycleRegistry()) {
            var persistence = runtime.createPersistenceGraph();
            try (var connection = persistence.getDataSource().getConnection()) {
                assertThat(connection.getMetaData().getURL()).contains("libresonic");
                try (var columns = connection.getMetaData().getColumns(null, "PUBLIC", "MEDIA_FILE", "ARTIST_NAMES")) {
                    assertThat(columns.next()).as("track artists column added to the legacy catalog").isTrue();
                }
            }
            assertThat(persistence.getJdbcHelper().queryForList(
                    "select count(*) from databasechangelog where id=?", Integer.class, "persist-track-artist-values"))
                    .containsExactly(1);
        }
    }
}
