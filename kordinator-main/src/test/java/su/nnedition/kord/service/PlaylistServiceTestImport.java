package su.nnedition.kord.service;

import su.nnedition.kord.domain.MediaFile;
import su.nnedition.kord.domain.Playlist;
import su.nnedition.kord.service.media.MediaFileService;
import su.nnedition.kord.service.playlist.DefaultPlaylistImportHandler;
import org.apache.commons.io.FileUtils;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@RunWith(MockitoJUnitRunner.class)
public class PlaylistServiceTestImport {
    private PlaylistService playlistService;
    @Mock private PlaylistRuntimeStorage storage;
    @Mock private MediaFileService mediaFileService;
    @Mock private SettingsService settingsService;
    @Mock private SecurityService securityService;
    @Mock private PathWatcherService pathWatcherService;
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Before
    public void setup() {
        when(storage.adminId()).thenReturn(7L);
        when(storage.createImported(anyLong(), anyString(), anyString(), any(Instant.class), anyList())).thenReturn(23);
        when(storage.get(23)).thenReturn(new Playlist());
        when(mediaFileService.getMediaFile(any(Path.class))).thenAnswer(invocation -> {
            MediaFile file = new MediaFile();
            file.setId((int) (Math.random() * 100000) + 1);
            file.setPath(invocation.getArgument(0).toString());
            file.setPresent(true);
            return file;
        });
        DefaultPlaylistImportHandler importer = new DefaultPlaylistImportHandler(mediaFileService, settingsService);
        playlistService = new PlaylistService(storage, securityService, settingsService,
                Collections.emptyList(), Collections.singletonList(importer), pathWatcherService);
    }

    @Test public void testImportFromM3U() throws Exception { assertImport(".m3u", (f) -> "#EXTM3U\n" + locations(f)); }
    @Test public void testImportFromPLS() throws Exception { assertImport(".pls", (f) -> "[playlist]\nFile1=" + f.get(0) + "\nFile2=" + f.get(1) + "\nFile3=" + f.get(2) + "\n"); }
    @Test public void testImportFromXSPF() throws Exception {
        assertImport(".xspf", (f) -> "<?xml version=\"1.0\" encoding=\"UTF-8\"?><playlist version=\"1\" xmlns=\"http://xspf.org/ns/0/\"><trackList>" +
                f.stream().map(p -> "<track><location>file://" + p + "</location></track>").reduce("", String::concat) + "</trackList></playlist>");
    }

    private void assertImport(String extension, java.util.function.Function<List<String>, String> content) throws Exception {
        List<String> locations = List.of(folder.newFile().getAbsolutePath(), folder.newFile().getAbsolutePath(), folder.newFile().getAbsolutePath());
        for (String location : locations) FileUtils.touch(new File(location));
        String source = "playlist" + extension;
        playlistService.importPlaylist("ignoredLegacyUser", "test-playlist", source, Paths.get(source),
                new ByteArrayInputStream(content.apply(locations).getBytes(StandardCharsets.UTF_8)), null);
        @SuppressWarnings("unchecked") ArgumentCaptor<List<MediaFile>> tracks = (ArgumentCaptor) ArgumentCaptor.forClass(List.class);
        verify(storage).createImported(eq(7L), eq("test-playlist"), eq(source), any(Instant.class), tracks.capture());
        assertEquals(3, tracks.getValue().size());
    }

    private String locations(List<String> files) { return String.join("\n", files) + "\n"; }
}
