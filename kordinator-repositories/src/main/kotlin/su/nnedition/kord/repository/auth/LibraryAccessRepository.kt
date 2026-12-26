package su.nnedition.kord.repository.auth

interface LibraryAccessRepository {
    fun replace(userId: Long, libraryIds: Set<Long>): Boolean
    fun allowedLibraries(userId: Long): Set<Long>?
    fun remove(libraryId: Long): Int
}
