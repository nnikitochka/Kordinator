package su.nnedition.kord.domain.catalog

import kotlin.test.Test
import kotlin.test.assertEquals

class CatalogArtistDetailsTest {
    @Test
    fun separatesPerformancesFromAlbumOwnershipAndKeepsTrackOrder() {
        val guest = track(1, "Other", "Guest")
        val first = track(2, "Beta", "Artist")
        val second = track(3, "Beta", "Artist")
        val details = CatalogArtistDetails(
            7, 4, "Artist", listOf(guest, first),
            listOf(first, track(4, "alpha", "Artist"), second, track(5, "  ", "Artist")),
        )

        assertEquals(listOf(guest, first), details.tracks)
        assertEquals(CatalogArtist(7, 4, "Artist", 2, 2), details.summary())
        assertEquals(listOf("alpha", "Beta"), details.albums().map { it.name })
        assertEquals(2L, details.albums().last().trackCount)
        assertEquals(20L, details.albums().last().durationSeconds)
    }

    @Test
    fun albumOwnerNeedNotBeAPerformer() {
        val details = CatalogArtistDetails(7, 4, "Owner", emptyList(), listOf(track(1, "Compilation", "Owner")))
        assertEquals(CatalogArtist(7, 4, "Owner", 1, 0), details.summary())
        assertEquals("Owner", details.albums().single().artist)
    }

    private fun track(id: Long, album: String, owner: String) = CatalogTrack(
        id, 4, "$id.flac", "Song", "Artist", album, owner, null, null, null, null, 10, 0, null,
        albumId = when (album) {
            "Beta" -> 11L
            "  " -> null
            else -> id
        },
    )
}
