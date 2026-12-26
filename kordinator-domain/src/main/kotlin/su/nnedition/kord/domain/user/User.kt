package su.nnedition.kord.domain.user

import su.nnedition.kord.serialization.KordinatorJson
import java.util.Collections

/**
 * Представляет пользователя.
 */
open class User(
    val username: String,
    var email: String?,
    var bytesStreamed: Long,
    var bytesDownloaded: Long,
    var bytesUploaded: Long,
    open var roles: Set<Role>
) {
    constructor(username: String, email: String?) : this(
        username, email, 0, 0, 0, Collections.emptySet()
    )

    val isAdminRole: Boolean get() = roles.contains(Role.ADMIN)
    val isSettingsRole: Boolean get() = roles.contains(Role.SETTINGS)
    val isCommentRole: Boolean get() = roles.contains(Role.COMMENT)
    val isDownloadRole: Boolean get() = roles.contains(Role.DOWNLOAD)
    val isUploadRole: Boolean get() = roles.contains(Role.UPLOAD)
    val isPlaylistRole: Boolean get() = roles.contains(Role.PLAYLIST)
    val isCoverArtRole: Boolean get() = roles.contains(Role.COVERART)
    val isStreamRole: Boolean get() = roles.contains(Role.STREAM)
    val isShareRole: Boolean get() = roles.contains(Role.SHARE)

    override fun toString(): String = "$username ${KordinatorJson.storageEncodeOrNull(roles)}"

    enum class Role {
        ADMIN, SETTINGS, DOWNLOAD, UPLOAD, PLAYLIST, COVERART, COMMENT, STREAM, SHARE
    }

    companion object {
        const val USERNAME_ADMIN = "admin"
        const val USERNAME_GUEST = "guest"
        const val USERNAME_ANONYMOUS = "anonymous"
    }
}
