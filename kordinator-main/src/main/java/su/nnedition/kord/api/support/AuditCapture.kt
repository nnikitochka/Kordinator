package su.nnedition.kord.api.support

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.audit.AuditResult
import su.nnedition.kord.audit.InitiatorType
import su.nnedition.kord.security.LocalUserPrincipal

/** Record a successful, user initiated administrative change without exposing request secrets. */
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
    auditEventRecorder?.let { recorder -> withContext(Dispatchers.IO) { recorder.record(adminAuditEvent(actor, category, action, targetType, targetId, targetName, summary, details, result, operationId)) } }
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

/** Record a user initiated action where authentication deliberately has no account identity (setup/recovery). */
suspend fun ApiContext.recordAnonymousUserAction(action: String, targetId: String?, targetName: String?) {
    auditEventRecorder?.let { recorder -> withContext(Dispatchers.IO) {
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
