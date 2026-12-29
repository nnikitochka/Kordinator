package su.nnedition.kord.ktor

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import su.nnedition.kord.domain.user.PlayerInfo
import su.nnedition.kord.security.LocalAuthService

internal fun LocalAuthService.testPlayer(token: String): String =
    requireNotNull(players.register(requireNotNull(authenticate(token)), null, PlayerInfo("Kord", "1", "Linux", "test")))

internal suspend fun HttpClient.registerTestPlayer(token: String? = null, share: String? = null): String {
    val path = if (share == null) "/api/v1/players" else "/api/v1/public/shares/$share/players"
    val result = post(path) {
        if (token != null) bearerAuth(token)
        contentType(ContentType.Application.Json)
        setBody("""{"client":"Kord","version":"1","platform":"Linux","device":"test"}""")
    }
    check(result.status.value == 200) { result.bodyAsText() }
    return jacksonObjectMapper().readTree(result.bodyAsText()).get("id").asText()
}

internal fun HttpRequestBuilder.playerAuth(token: String, id: String) {
    bearerAuth(token)
    headers.append("X-Player-Id", id)
}
