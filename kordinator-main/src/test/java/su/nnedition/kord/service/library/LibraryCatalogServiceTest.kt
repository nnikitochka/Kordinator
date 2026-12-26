package su.nnedition.kord.service.library

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import su.nnedition.kord.dao.MediaFileDao
import su.nnedition.kord.dao.MusicFolderDao
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.service.media.MediaFolderService

class LibraryCatalogServiceTest {
    private val files = mock(MediaFileDao::class.java)
    private val stored = mock(MusicFolderDao::class.java)
    private val folders = MediaFolderService(stored, files)
    private val one = folder(1)
    private val two = folder(2)

    init {
        doReturn(listOf(one, two, folder(3, enabled = false))).`when`(stored).getAllMusicFolders()
    }

    @Test
    fun requestedLibraryCannotBroadenTheScope() {
        assertEquals(listOf(one, two), folders.accessibleFolders(null))
        assertTrue(folders.accessibleFolders(emptySet()).isEmpty())
        assertEquals(listOf(two), folders.accessibleFolders(setOf(2L, 3L)))
        assertTrue(folders.accessibleFolders(setOf(1L), 2L).isEmpty())
    }

    @Test
    fun videoPageUsesOnlyAccessibleFoldersAndExcludesTheLookaheadRow() {
        val first = MediaFile()
        doReturn(listOf(first, MediaFile())).`when`(files).getVideos(2, 4, listOf(two))
        val page = LibraryCatalogService(files, folders).videos(setOf(2L), limit = 1, offset = 4)
        assertEquals(listOf(first), page.items)
        assertTrue(page.hasMore)
    }

    @Test
    fun rejectsBlankPathsAndConflictingNamesBeforeUpdatingStorage() {
        val service = LibraryAdministrationService(folders, null, null)
        doReturn(emptyList<MusicFolder>()).`when`(stored).getDeletedMusicFolders()
        val invalid = assertFailsWith<LibraryAdministrationService.UpdateException> {
            service.create("Valid name", "   ")
        }
        assertEquals(LibraryAdministrationService.UpdateFailure.INVALID, invalid.failure)
        val conflict = assertFailsWith<LibraryAdministrationService.UpdateException> {
            service.renameOrMove(1, " FOLDER 2 ", null)
        }
        assertEquals(LibraryAdministrationService.UpdateFailure.EXISTS, conflict.failure)
    }

    private fun folder(id: Int, enabled: Boolean = true) =
        MusicFolder(id, Path.of("."), "Folder $id", MusicFolder.Type.MEDIA, enabled, null)
}
