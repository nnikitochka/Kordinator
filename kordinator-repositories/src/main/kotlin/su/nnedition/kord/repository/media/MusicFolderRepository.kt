package su.nnedition.kord.repository.media

import su.nnedition.kord.domain.MusicFolder

/** Доступ к зарегистрированным музыкальным папкам и их связям с медиафайлами. */
interface MusicFolderRepository {
    fun getAllMusicFolders(): List<MusicFolder>
    fun getDeletedMusicFolders(): List<MusicFolder>
    fun getMusicFolderForPath(path: String): MusicFolder?
    fun createMusicFolder(musicFolder: MusicFolder)
    fun deleteMusicFolder(id: Int?)
    fun expungeMusicFolders()
    fun updateMusicFolderId(oldId: Int?, newId: Int?)
    fun reassignChildren(from: MusicFolder, to: MusicFolder)
    fun updateMusicFolder(musicFolder: MusicFolder)
    fun getMusicFoldersForUser(username: String): List<MusicFolder>
    fun setMusicFoldersForUser(username: String, musicFolderIds: Collection<Int>)
}
