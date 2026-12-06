package su.nnedition.kord.service;

import chameleon.playlist.SpecificPlaylist;
import su.nnedition.kord.domain.Playlist;
import su.nnedition.kord.service.media.MediaFileService;
import su.nnedition.kord.service.media.MediaFolderService;
import su.nnedition.kord.service.playlist.DefaultPlaylistExportHandler;
import su.nnedition.kord.service.playlist.DefaultPlaylistImportHandler;
import su.nnedition.kord.service.playlist.XspfPlaylistExportHandler;
import su.nnedition.kord.service.playlist.XspfPlaylistImportHandler;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

public class PlaylistServiceHandlerOrderTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void specializedHandlersTakePriorityWhenConstructedManually() throws Exception {
        PlaylistRuntimeStorage storage = mock(PlaylistRuntimeStorage.class);
        SecurityService security = mock(SecurityService.class);
        SettingsService settings = mock(SettingsService.class);
        PathWatcherService watcher = mock(PathWatcherService.class);
        MediaFileService mediaFiles = mock(MediaFileService.class);
        MediaFolderService folders = mock(MediaFolderService.class);
        DefaultPlaylistExportHandler defaultExport = spy(new DefaultPlaylistExportHandler(storage, folders));
        XspfPlaylistExportHandler xspfExport = spy(new XspfPlaylistExportHandler(storage, folders, mock(CoverArtService.class)));
        DefaultPlaylistImportHandler defaultImport = spy(new DefaultPlaylistImportHandler(mediaFiles, settings));
        XspfPlaylistImportHandler xspfImport = spy(new XspfPlaylistImportHandler(mediaFiles, settings));
        Playlist playlist = new Playlist();
        playlist.setId(23);
        playlist.setName("Handler priority");
        playlist.setUsername("testUser");
        playlist.setShared(true);
        doReturn(mock(SpecificPlaylist.class)).when(xspfExport).handle(eq(23), any());
        when(settings.getPlaylistExportFormat()).thenReturn("xspf");
        when(settings.getPlaylistFolder()).thenReturn(folder.getRoot().toPath().resolve("missing").toString());
        when(storage.adminId()).thenReturn(7L);
        when(storage.refreshImported(eq(23), any(), anyList())).thenReturn(true);
        when(storage.get(23)).thenReturn(playlist);
        PlaylistService service = new PlaylistService(storage, security, settings,
                List.of(defaultExport, xspfExport), List.of(defaultImport, xspfImport), watcher);

        service.exportPlaylist(23, new ByteArrayOutputStream());
        verify(xspfExport).handle(eq(23), any());
        verify(defaultExport, never()).handle(eq(23), any());

        String xspf = "<playlist version=\"1\" xmlns=\"http://xspf.org/ns/0/\"><trackList/></playlist>";
        service.importPlaylist("testUser", "Handler priority", "test.xspf", Path.of("test.xspf"),
                new ByteArrayInputStream(xspf.getBytes(StandardCharsets.UTF_8)), playlist);
        verify(xspfImport).handle(any(), eq(Path.of("test.xspf")));
        verify(defaultImport, never()).handle(any(), any());
        verify(storage).refreshImported(eq(23), any(), anyList());
    }
}
