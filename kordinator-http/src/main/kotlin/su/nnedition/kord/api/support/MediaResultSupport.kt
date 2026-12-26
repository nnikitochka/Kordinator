package su.nnedition.kord.api.support

import su.nnedition.kord.api.module.artwork.ArtworkSearchResponse
import su.nnedition.kord.api.module.artwork.EmbeddedArtworkResponse
import su.nnedition.kord.api.module.metadata.MetadataIssueKind
import su.nnedition.kord.api.module.metadata.MetadataIssuePageResponse
import su.nnedition.kord.api.module.metadata.MetadataIssueResponse
import su.nnedition.kord.api.module.video.playback.VideoPlaybackSessionResponse
import su.nnedition.kord.domain.metadata.MetadataIssue
import su.nnedition.kord.domain.metadata.MetadataIssuePage
import su.nnedition.kord.service.ArtworkSearchResult
import su.nnedition.kord.service.EmbeddedArtworkResult
import su.nnedition.kord.service.VideoPlaybackSession

internal fun ArtworkSearchResult.toResponse() = ArtworkSearchResponse(imageUrl, artist, album)

internal fun EmbeddedArtworkResult.toResponse() = EmbeddedArtworkResponse(trackId)

internal fun VideoPlaybackSession.toResponse() = VideoPlaybackSessionResponse(id, videoId, playlistUrl, expiresAt)

private fun MetadataIssue.toResponse() = MetadataIssueResponse(
    trackId, directoryId, libraryId, relativePath, title, artist, album, albumArtist, releaseDate,
    issueTypes.map { MetadataIssueKind.valueOf(it.name) },
)

internal fun MetadataIssuePage.toResponse() = MetadataIssuePageResponse(items.map { it.toResponse() }, limit, offset, hasMore)
