package su.nnedition.kord.api.support

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.UnsupportedMediaTypeException
import io.ktor.server.request.receive
import kotlinx.coroutines.CancellationException
import su.nnedition.kord.api.error.ApiError

/** Receives a typed JSON body and maps request decoding errors to the API's invalid_request response. */
internal suspend inline fun <reified T : Any> ApplicationCall.receiveJsonRequest(
    errorMessage: String,
    catchOtherExceptions: Boolean = true,
): T? = try {
    receive<T>()
} catch (failure: Exception) {
    failure.cancellationCause()?.let { throw it }
    if (!catchOtherExceptions && failure !is BadRequestException &&
        failure !is ContentTransformationException && failure !is UnsupportedMediaTypeException
    ) {
        throw failure
    }
    respondJson(ApiError("invalid_request", errorMessage), HttpStatusCode.BadRequest)
    null
}

@PublishedApi
internal fun Throwable.cancellationCause(): CancellationException? {
    var cause: Throwable? = this
    while (cause != null) {
        if (cause is CancellationException) return cause
        cause = cause.cause
    }
    return null
}
