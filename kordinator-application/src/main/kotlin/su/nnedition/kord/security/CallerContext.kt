package su.nnedition.kord.security

import su.nnedition.kord.domain.user.User
import java.util.Collections
import java.util.Objects

/**
 * Неизменяемые сведения об идентичности и правах для одного запроса.
 *
 * Этот объект намеренно не зависит от servlet, Spring Security и
 * локальных переменных корутин или потоков. Маршрут может безопасно передавать его через точки
 * приостановки, не меняя идентичность, связанную с запросом.
 */
class CallerContext(
    username: String?,
    roles: Set<User.Role>?,
    folderIds: Set<Int>?,
    val isAuthenticated: Boolean
) {
    val username: String = Objects.requireNonNull(username, "username")!!
    val roles: Set<User.Role> = immutableCopy(roles, "roles")
    val folderIds: Set<Int> = immutableCopy(folderIds, "folderIds")

    fun hasRole(role: User.Role?): Boolean = role != null && roles.contains(role)

    fun hasFolderAccess(folderId: Int): Boolean = folderIds.contains(folderId)

    companion object {
        private val ANONYMOUS = CallerContext(User.USERNAME_ANONYMOUS, emptySet(), emptySet(), false)

        @JvmStatic
        fun anonymous(): CallerContext = ANONYMOUS

        private fun <T> immutableCopy(values: Set<T>?, name: String): Set<T> {
            val nonNullValues = Objects.requireNonNull(values, name)!!
            return if (nonNullValues.isEmpty()) Collections.emptySet() else java.util.Set.copyOf(nonNullValues)
        }
    }
}
