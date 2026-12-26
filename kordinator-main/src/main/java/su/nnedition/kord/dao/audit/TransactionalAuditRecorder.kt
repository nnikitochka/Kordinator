package su.nnedition.kord.dao.audit

import java.sql.Connection
import su.nnedition.kord.audit.AuditEvent

/** Добавляет запись через соединение вызывающего кода. Ошибки должны прерывать исходную транзакцию. */
fun interface TransactionalAuditRecorder {
    fun record(connection: Connection, event: AuditEvent)
}
