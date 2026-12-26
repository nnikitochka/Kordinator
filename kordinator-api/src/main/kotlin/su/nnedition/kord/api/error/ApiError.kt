package su.nnedition.kord.api.error

import kotlinx.serialization.Serializable

@Serializable
data class ApiError(
    val code: String,
    val message: String,
) {
    companion object {
        @JvmStatic
        fun invalidRequest(message: String) = ApiError("invalid_request", message)
        @JvmStatic
        fun unavailable(message: String) = ApiError("unavailable", message)
        @JvmStatic
        fun forbidden(message: String) = ApiError("forbidden", message)
    }
}
