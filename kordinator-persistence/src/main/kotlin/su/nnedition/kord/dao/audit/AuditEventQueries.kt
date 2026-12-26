package su.nnedition.kord.dao.audit

import java.sql.Connection
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.audit.AuditEventFilter
import su.nnedition.kord.audit.AuditEventRecord
import su.nnedition.kord.audit.AuditResult
import su.nnedition.kord.audit.InitiatorType
import su.nnedition.kord.serialization.KordinatorJson

/** Основная база данных привязывает временные отметки как параметры, а архивы SQLite хранят строки UTC фиксированной длины. */
internal fun Connection.queryEvents(
    filter: AuditEventFilter,
    maxRows: Int,
    timestamp: (Instant) -> Any,
): List<AuditEventRecord> {
    val clauses = mutableListOf<String>()
    val args = mutableListOf<Any>()

    fun condition(sql: String, vararg values: Any) {
        clauses += sql
        args.addAll(values)
    }

    fun match(id: String, name: String, text: String?) {
        if (text.isNullOrBlank()) return
        val escaped = text.lowercase().replace("!", "!!").replace("%", "!%").replace("_", "!_")
        condition(
            "(LOWER(COALESCE($id, '')) LIKE ? ESCAPE '!' OR LOWER(COALESCE($name, '')) LIKE ? ESCAPE '!')",
            "%$escaped%", "%$escaped%",
        )
    }

    filter.from?.let { condition("occurred_at >= ?", timestamp(it)) }
    filter.to?.let { condition("occurred_at <= ?", timestamp(it)) }
    filter.category?.let { condition("category = ?", it) }
    filter.initiatorType?.let { condition("initiator_type = ?", it.name) }
    match("initiator_id", "initiator_name", filter.initiator)
    match("target_id", "target_name", filter.target)
    filter.result?.let { condition("result = ?", it.name) }
    filter.before?.let {
        val time = timestamp(it.occurredAt)
        condition("(occurred_at < ? OR (occurred_at = ? AND id < ?))", time, time, it.id)
    }
    val where = if (clauses.isEmpty()) "" else " WHERE " + clauses.joinToString(" AND ")
    return prepareStatement("SELECT * FROM event_journal$where ORDER BY occurred_at DESC, id DESC LIMIT ?").use { statement ->
        args.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
        statement.setInt(args.size + 1, maxRows)
        statement.executeQuery().use { it.records() }
    }
}

internal fun ResultSet.records(): List<AuditEventRecord> = buildList {
    while (next()) add(eventRecord())
}

internal fun ResultSet.eventRecord(): AuditEventRecord {
    val time = when (val value = getObject("occurred_at")) {
        is Timestamp -> value.toInstant()
        else -> Instant.parse(value.toString())
    }
    val details = getString("details_json")?.let {
        runCatching { KordinatorJson.storage.decodeFromString<Map<String, String>>(it) }.getOrNull()
    }.orEmpty()
    val event = AuditEvent(
        category = getString("category"),
        action = getString("action"),
        initiatorType = InitiatorType.valueOf(getString("initiator_type")),
        initiatorId = getString("initiator_id"),
        initiatorName = getString("initiator_name"),
        targetType = getString("target_type"),
        targetId = getString("target_id"),
        targetName = getString("target_name"),
        result = AuditResult.valueOf(getString("result")),
        summary = getString("summary"),
        details = details,
        operationId = getString("operation_id"),
        occurredAt = time,
    )
    return AuditEventRecord(getLong("id"), event)
}
