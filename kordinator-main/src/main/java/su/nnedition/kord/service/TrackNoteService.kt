package su.nnedition.kord.service

import su.nnedition.kord.repository.user.TrackNoteRepository
import su.nnedition.kord.domain.user.TrackNote

/** Хранит личные заметки к трекам для каждого аккаунта, не меняя медиафайлы и общие метаданные каталога. */
class TrackNoteService(
    private val notes: TrackNoteRepository,
    private val mediaCatalog: MediaCatalogService,
) {
    fun get(userId: Long, trackId: Long): TrackNote? = notes.get(userId, trackId)

    fun set(
        userId: Long,
        trackId: Long,
        note: String,
        accessibleLibraryIds: Set<Long>? = null,
    ): Boolean {
        val normalized = note.trim()
        require(normalized.isNotEmpty()) { "Note must not be blank" }
        require(normalized.length <= MAX_NOTE_LENGTH) { "Note must be at most $MAX_NOTE_LENGTH characters" }
        if (mediaCatalog.track(trackId, accessibleLibraryIds) == null) return false
        return notes.save(userId, trackId, normalized)
    }

    fun delete(userId: Long, trackId: Long, accessibleLibraryIds: Set<Long>? = null): Boolean {
        if (mediaCatalog.track(trackId, accessibleLibraryIds) == null) return false
        return notes.delete(userId, trackId)
    }

    private companion object {
        const val MAX_NOTE_LENGTH = 4096
    }
}
