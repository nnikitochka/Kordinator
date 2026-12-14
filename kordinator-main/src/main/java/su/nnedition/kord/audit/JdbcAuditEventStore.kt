package su.nnedition.kord.audit

import org.slf4j.LoggerFactory
import su.nnedition.kord.dao.JdbcHelper
import su.nnedition.kord.dao.RowMapper
import su.nnedition.kord.serialization.KordinatorJson
import java.sql.Timestamp
import java.sql.Connection
import java.time.Instant
import java.util.Base64

class JdbcAuditEventStore(
    private val jdbc: JdbcHelper
) : AuditEventStore {
    override fun record(event: AuditEvent) {
        try {
            jdbc.update(INSERT_SQL, *parameters(event))
        } catch (e: Exception) {
            // Audit persistence must never change the outcome of the operation being observed.
            logger.warn("Could not append event journal entry", e)
        }
    }

    override fun record(connection: Connection, event: AuditEvent) {
        val statement = connection.prepareStatement(INSERT_SQL)
        try {
            parameters(event).forEachIndexed { index, value -> statement.setObject(index + 1, value) }
            statement.executeUpdate()
        } finally {
            statement.close()
        }
    }

    override fun list(filter: AuditEventFilter): AuditEventPage {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<Any?>()
        filter.from?.let { clauses += "occurred_at >= ?"; args += Timestamp.from(it) }
        filter.to?.let { clauses += "occurred_at <= ?"; args += Timestamp.from(it) }
        filter.category?.let { clauses += "category = ?"; args += it }
        filter.initiatorType?.let { clauses += "initiator_type = ?"; args += it.name }
        filter.initiator?.takeIf(String::isNotBlank)?.let { clauses += "(lower(coalesce(initiator_id, '')) like ? escape '!' or lower(coalesce(initiator_name, '')) like ? escape '!')"; val v = "%${escapeLike(it.lowercase())}%"; args += v; args += v }
        filter.target?.takeIf(String::isNotBlank)?.let { clauses += "(lower(coalesce(target_id, '')) like ? escape '!' or lower(coalesce(target_name, '')) like ? escape '!')"; val v = "%${escapeLike(it.lowercase())}%"; args += v; args += v }
        filter.result?.let { clauses += "result = ?"; args += it.name }
        filter.before?.let { clauses += "(occurred_at < ? or (occurred_at = ? and id < ?))"; val t = Timestamp.from(it.occurredAt); args += t; args += t; args += it.id }
        val where = if (clauses.isEmpty()) "" else " where " + clauses.joinToString(" and ")
        val rows = jdbc.query(
            "select * from event_journal$where order by occurred_at desc, id desc limit ?",
            ROW_MAPPER, *(args + (filter.limit.coerceIn(1, 200) + 1)).toTypedArray(),
        )
        val hasMore = rows.size > filter.limit.coerceIn(1, 200)
        val page = rows.take(filter.limit.coerceIn(1, 200))
        return AuditEventPage(page, if (hasMore) page.lastOrNull()?.let { encodeCursor(AuditCursor(it.event.occurredAt, it.id)) } else null)
    }

    companion object {
        private const val INSERT_SQL = "insert into event_journal (occurred_at, category, action, initiator_type, initiator_id, initiator_name, target_type, target_id, target_name, result, summary, details_json, operation_id) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
        private const val MAX_DETAILS_JSON_CHARS = 3800
        private val logger = LoggerFactory.getLogger(JdbcAuditEventStore::class.java)
        private fun parameters(event: AuditEvent): Array<Any?> = arrayOf(
            Timestamp.from(event.occurredAt), event.category.take(128), event.action.take(128), event.initiatorType.name,
            event.initiatorId?.take(255), event.initiatorName?.take(512), event.targetType?.take(128), event.targetId?.take(255),
            event.targetName?.take(512), event.result.name, event.summary?.take(2000), encodeDetails(event.details), event.operationId?.take(255),
        )
        private fun encodeDetails(details: Map<String, String>): String {
            val safe = linkedMapOf<String, String>()
            val redacted = details.filterKeys { key ->
                val normalized = key.lowercase().replace("-", "_")
                listOf("password", "passwd", "token", "secret", "authorization", "cookie", "credential", "api_key", "apikey").none(normalized::contains)
            }
            var omitted = redacted.size != details.size
            for ((rawKey, rawValue) in redacted.entries.take(64)) {
                val key = rawKey.take(128)
                val value = rawValue.take(512)
                if (key != rawKey || value != rawValue) omitted = true
                safe[key] = value
                if (KordinatorJson.storage.encodeToString(safe).length > MAX_DETAILS_JSON_CHARS) {
                    safe.remove(key)
                    omitted = true
                    break
                }
            }
            if (redacted.size > 64) omitted = true
            if (omitted) safe["_truncated_or_redacted"] = "true"
            return KordinatorJson.storage.encodeToString(safe)
        }
        private fun escapeLike(value: String): String = value.replace("!", "!!").replace("%", "!%").replace("_", "!_")
        private val ROW_MAPPER = RowMapper { rs, _ ->
            val occurredAt = rs.getTimestamp("occurred_at").toInstant()
            val details = rs.getString("details_json")?.let { runCatching { KordinatorJson.storage.decodeFromString<Map<String, String>>(it) }.getOrNull() }.orEmpty()
            AuditEventRecord(rs.getLong("id"), AuditEvent(
                category = rs.getString("category"), action = rs.getString("action"),
                initiatorType = InitiatorType.valueOf(rs.getString("initiator_type")), initiatorId = rs.getString("initiator_id"),
                initiatorName = rs.getString("initiator_name"), targetType = rs.getString("target_type"), targetId = rs.getString("target_id"),
                targetName = rs.getString("target_name"), result = AuditResult.valueOf(rs.getString("result")), summary = rs.getString("summary"),
                details = details, operationId = rs.getString("operation_id"), occurredAt = occurredAt,
            ))
        }
        fun encodeCursor(cursor: AuditCursor): String = Base64.getUrlEncoder().withoutPadding().encodeToString("${cursor.occurredAt}|${cursor.id}".toByteArray())
        fun decodeCursor(value: String?): AuditCursor? {
            if (value.isNullOrBlank()) return null
            return runCatching {
                val (time, id) = String(Base64.getUrlDecoder().decode(value)).split('|', limit = 2)
                AuditCursor(Instant.parse(time), id.toLong())
            }.getOrNull()
        }
    }
}
