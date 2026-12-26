package su.nnedition.kord.api.support

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.audit.AuditResult
import su.nnedition.kord.audit.InitiatorType
import su.nnedition.kord.security.LocalUserPrincipal

/** Регистрирует успешное административное изменение, инициированное пользователем, не раскрывая секреты запроса. */
suspend fun ApiContext.recordAdminChange(
    actor: LocalUserPrincipal,
    category: String,
    action: String,
    targetType: String,
    targetId: String? = null,
    targetName: String? = null,
    summary: String? = null,
    details: Map<String, String> = emptyMap(),
    result: AuditResult = AuditResult.SUCCESS,
    operationId: String? = null,
) {
    audit.recorder?.let { recorder -> withContext(Dispatchers.IO) { recorder.record(adminAuditEvent(actor, category, action, targetType, targetId, targetName, summary, details, result, operationId)) } }
}

fun ApiContext.adminAuditEvent(
    actor: LocalUserPrincipal,
    category: String,
    action: String,
    targetType: String,
    targetId: String? = null,
    targetName: String? = null,
    summary: String? = null,
    details: Map<String, String> = emptyMap(),
    result: AuditResult = AuditResult.SUCCESS,
    operationId: String? = null,
): AuditEvent = AuditEvent(
    category = category,
    action = action,
    initiatorType = InitiatorType.USER,
    initiatorId = actor.id.toString(),
    initiatorName = actor.username,
    targetType = targetType,
    targetId = targetId,
    targetName = targetName,
    result = result,
    summary = summary,
    details = details,
    operationId = operationId,
)

/** Регистрирует действие пользователя, для которого аутентификация намеренно не устанавливает личность учётной записи (настройка/восстановление). */
suspend fun ApiContext.recordAnonymousUserAction(action: String, targetId: String?, targetName: String?) {
    audit.recorder?.let { recorder -> withContext(Dispatchers.IO) {
        recorder.record(
            AuditEvent(
                category = "user",
                action = action,
                initiatorType = InitiatorType.USER,
                targetType = "user",
                targetId = targetId,
                targetName = targetName,
                result = AuditResult.SUCCESS,
            )
        )
    } }
}
