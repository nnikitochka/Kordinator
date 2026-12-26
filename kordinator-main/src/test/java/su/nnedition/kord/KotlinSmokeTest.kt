package su.nnedition.kord

import su.nnedition.kord.util.StringUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KotlinSmokeTest {

    @Test
    fun testKotlinCompilationAndJavaInterop() {
        // Проверка стандартной библиотеки Kotlin
        val list = listOf("kordinator", "kotlin")
        assertEquals(2, list.size)

        // Вызов Kotlin-кодом Java-кода из kordinator-main
        val tokens = StringUtil.split("kordinator advanced kotlin")
        assertEquals(3, tokens.size)
        assertEquals("kotlin", tokens[2])
    }
}
