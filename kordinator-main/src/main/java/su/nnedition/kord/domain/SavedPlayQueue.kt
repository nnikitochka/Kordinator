package su.nnedition.kord.domain

import java.time.Instant

/**
 * Используется для сохранения состояния очереди воспроизведения пользователя.
 *
 * Позволяет передавать очередь воспроизведения (включая текущий трек и позицию
 * внутри него) между клиентскими приложениями.
 */
open class SavedPlayQueue(
    var id: Int?,
    var username: String?,
    var mediaFileIds: List<Int>?,
    var currentMediaFileId: Int?,
    var positionMillis: Long?,
    var changed: Instant?,
    var changedBy: String?
)
