package su.nnedition.kord.dao.catalog

import java.sql.PreparedStatement

internal fun Long.toCoreFolderId(): Int {
    require(this in 0..Int.MAX_VALUE.toLong()) { "Music folder ID is outside the supported range" }
    return toInt()
}

internal fun libraryScope(libraryIds: Set<Long>?, prefix: String = ""): String = when {
    libraryIds == null -> ""
    libraryIds.isEmpty() -> " AND 1 = 0"
    else -> " AND ${prefix}folder_id IN (${libraryIds.joinToString(",") { "?" }})"
}

internal fun bindLibraryScope(statement: PreparedStatement, firstIndex: Int, libraryIds: Set<Long>?): Int {
    if (libraryIds == null || libraryIds.isEmpty()) return firstIndex
    libraryIds.sorted().forEachIndexed { index, id -> statement.setLong(firstIndex + index, id) }
    return firstIndex + libraryIds.size
}
