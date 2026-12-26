package su.nnedition.kord.api.services

import su.nnedition.kord.service.AudioTranscodingService
import su.nnedition.kord.service.CaptionService
import su.nnedition.kord.service.PlayerService
import su.nnedition.kord.service.SavedPlayQueueService
import su.nnedition.kord.service.ScrobbleService
import su.nnedition.kord.service.TrackBookmarkService
import su.nnedition.kord.service.VideoBookmarkService
import su.nnedition.kord.service.VideoPlaybackSessionService
import su.nnedition.kord.service.listening.ListeningService
import su.nnedition.kord.service.transcoding.TranscodingService

class PlaybackServices(
    val queue: SavedPlayQueueService? = null,
    val bookmarks: TrackBookmarkService? = null,
    val videoBookmarks: VideoBookmarkService? = null,
    val video: VideoPlaybackSessionService? = null,
    val captions: CaptionService? = null,
    val listening: ListeningService? = null,
    val scrobbling: ScrobbleService? = null,
    val transcoding: TranscodingService? = null,
    val players: PlayerService? = null,
) {
    internal val audioTranscoding = transcoding?.let(::AudioTranscodingService)
}
