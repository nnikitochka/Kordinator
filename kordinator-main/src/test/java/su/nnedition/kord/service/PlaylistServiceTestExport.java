package su.nnedition.kord.service;

import su.nnedition.kord.domain.MediaFile;
import su.nnedition.kord.domain.MusicFolder;
import su.nnedition.kord.service.media.MediaFolderService;
import su.nnedition.kord.service.playlist.DefaultPlaylistExportHandler;
import org.apache.commons.io.IOUtils;
import org.apache.commons.io.output.ByteArrayOutputStream;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

public class PlaylistServiceTestExport {
    private PlaylistService playlistService;
    private PlaylistRuntimeStorage storage;
    private MediaFolderService mediaFolderService;
    private SettingsService settingsService;
    private SecurityService securityService;
    private PathWatcherService pathWatcherService;

    @Before
    public void setup() {
        storage = mock(PlaylistRuntimeStorage.class);
        mediaFolderService = mock(MediaFolderService.class);
        settingsService = mock(SettingsService.class);
        securityService = mock(SecurityService.class);
        pathWatcherService = mock(PathWatcherService.class);
        when(mediaFolderService.getMusicFolderById(anyInt())).thenReturn(
                new MusicFolder(1, Paths.get(""), "Music", MusicFolder.Type.MEDIA, true, null));
        DefaultPlaylistExportHandler handler = new DefaultPlaylistExportHandler(storage, mediaFolderService);
        playlistService = new PlaylistService(storage, securityService, settingsService,
                Collections.singletonList(handler), Collections.emptyList(), pathWatcherService);
    }

    @Test
    public void testExportToM3U() throws Exception {
        when(storage.files(eq(23), eq(true))).thenReturn(getPlaylistFiles());
        when(settingsService.getPlaylistExportFormat()).thenReturn("m3u");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        playlistService.exportPlaylist(23, output);
        Assert.assertEquals(IOUtils.toString(getClass().getResourceAsStream("/PLAYLISTS/23.m3u")), output.toString());
    }

    private List<MediaFile> getPlaylistFiles() {
        List<MediaFile> files = new ArrayList<>();
        MediaFile first = new MediaFile(); first.setId(142); first.setFolderId(1); first.setPath("/some/path/to_album/to_artist/name - of - song.mp3"); first.setPresent(true); files.add(first);
        MediaFile second = new MediaFile(); second.setId(1235); second.setFolderId(1); second.setPath("/some/path/to_album2/to_artist/another song.mp3"); second.setPresent(true); files.add(second);
        MediaFile absent = new MediaFile(); absent.setId(198403); absent.setFolderId(1); absent.setPath("/some/path/to_album2/to_artist/another song2.mp3"); absent.setPresent(false); files.add(absent);
        return files;
    }
}
