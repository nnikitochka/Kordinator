package su.nnedition.kord.serialization

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

/** Preserves Jackson's epoch-seconds format; also accepts ISO strings. */
object InstantJsonSerializer : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("java.time.Instant", PrimitiveKind.DOUBLE)

    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(encoder: Encoder, value: Instant) {
        val seconds = BigDecimal.valueOf(value.epochSecond).add(BigDecimal.valueOf(value.nano.toLong(), 9))
        (encoder as JsonEncoder).encodeJsonElement(JsonUnquotedLiteral(seconds.toPlainString()))
    }

    override fun deserialize(decoder: Decoder): Instant {
        val value = (decoder as JsonDecoder).decodeJsonElement().jsonPrimitive.content
        return parse(value)
    }

    fun parse(value: String): Instant {
        if ('T' in value) return Instant.parse(value)
        val decimal = BigDecimal(value)
        val seconds = decimal.setScale(0, RoundingMode.FLOOR).longValueExact()
        val nanos = decimal.subtract(BigDecimal.valueOf(seconds)).movePointRight(9).longValueExact()
        return Instant.ofEpochSecond(seconds, nanos)
    }
}
