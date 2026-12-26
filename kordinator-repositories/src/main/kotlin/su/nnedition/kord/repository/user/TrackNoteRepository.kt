package su.nnedition.kord.repository.user

import su.nnedition.kord.domain.user.TrackNote

/** Доступ к личным заметкам учётных записей о треках. */
interface TrackNoteRepository {
    fun get(userId: Long, trackId: Long): TrackNote?
    fun save(userId: Long, trackId: Long, normalized: String): Boolean
    fun delete(userId: Long, trackId: Long): Boolean
}
