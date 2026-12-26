package su.nnedition.kord.cli

import java.io.Console
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import su.nnedition.kord.security.LocalAuthService

class CreateInitialAdminTest {
    private val auth = mock(LocalAuthService::class.java)
    private val console = mock(Console::class.java)
    private val password = "temporary password".toCharArray()

    @Test
    fun requiresInteractiveConsole() {
        assertFailsWith<IllegalStateException> { createInitialAdmin(auth, null) }
        verifyNoInteractions(auth)
    }

    @Test
    fun createsAdministratorAndClearsBothBuffers() {
        val confirmation = password.copyOf()
        stubInput(confirmation)
        createInitialAdmin(auth, console)
        verify(auth).createInitialAdmin("owner", "temporary password")
        assertTrue(password.all { it == '\u0000' })
        assertTrue(confirmation.all { it == '\u0000' })
    }

    @Test
    fun rejectsMismatchedPasswordsAndClearsBothBuffers() {
        val confirmation = "different password".toCharArray()
        stubInput(confirmation)
        assertFailsWith<IllegalArgumentException> { createInitialAdmin(auth, console) }
        verifyNoInteractions(auth)
        assertTrue(password.all { it == '\u0000' })
        assertTrue(confirmation.all { it == '\u0000' })
    }

    private fun stubInput(confirmation: CharArray) {
        doReturn(" owner ").`when`(console).readLine("Administrator username: ")
        doReturn(password).`when`(console).readPassword("Administrator password (minimum 12 characters): ")
        doReturn(confirmation).`when`(console).readPassword("Confirm administrator password: ")
    }
}
