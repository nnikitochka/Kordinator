package su.nnedition.kord.security

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ApiRoutePolicyTest {
    @Test
    fun `only versioned Kordinator API paths remain available`() {
        assertTrue(ApiRoutePolicy.isSupported("/api/v1"))
        assertTrue(ApiRoutePolicy.isSupported("/api/v1/auth/login"))
        assertTrue(ApiRoutePolicy.isSupported("/api/v1/tracks/42/stream"))
        assertTrue(ApiRoutePolicy.isSupported("/internal/ktor/api/v1/auth/login"))

        assertFalse(ApiRoutePolicy.isSupported("/api/v1legacy"))
        assertFalse(ApiRoutePolicy.isSupported("/internal/ktor/rest/getSong"))
        assertFalse(ApiRoutePolicy.isSupported("/rest/getSong"))
        assertFalse(ApiRoutePolicy.isSupported("/ext/stream"))
        assertFalse(ApiRoutePolicy.isSupported("/index.view"))
        assertFalse(ApiRoutePolicy.isSupported("/"))
    }
}
