package su.nnedition.kord.util

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.IOException

class LambdaUtilsTest {
    @Test
    fun adaptersReturnValuesAndWrapCheckedAndRuntimeExceptions() {
        val checked = IOException("broken")
        val supplier = LambdaUtils.uncheckSupplier(LambdaUtils.ThrowingSupplier<String, IOException> { throw checked })
        assertSame(checked, assertThrows(RuntimeException::class.java) { supplier.get() }.cause)
        val runtime = IllegalArgumentException("invalid")
        val consumer = LambdaUtils.uncheckConsumer(LambdaUtils.ThrowingConsumer<Int, Exception> { throw runtime })
        assertSame(runtime, assertThrows(RuntimeException::class.java) { consumer.accept(1) }.cause)
        val function = LambdaUtils.uncheckFunction(LambdaUtils.ThrowingFunction<Int, String, Exception> { "value=$it" })
        assertEquals("value=3", function.apply(3))
        val biFunction = LambdaUtils.uncheckBiFunction(LambdaUtils.ThrowingBiFunction<Int, Int, Int, Exception> { a, b -> a + b })
        assertEquals(5, biFunction.apply(2, 3))
        var result = 0
        LambdaUtils.uncheckBiConsumer(LambdaUtils.ThrowingBiConsumer<Int, Int, Exception> { a, b -> result = a + b }).accept(2, 4)
        assertEquals(6, result)
    }
}
