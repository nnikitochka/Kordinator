package su.nnedition.kord.serialization

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.util.Locale
import org.apache.commons.lang3.LocaleUtils

object LocaleJsonSerializer : KSerializer<Locale> {
    override val descriptor = PrimitiveSerialDescriptor("java.util.Locale", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Locale) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Locale {
        val value = decoder.decodeString()
        if ('-' in value && "_#" !in value) return Locale.forLanguageTag(value)
        val parts = value.split("_#", limit = 2)
        val base = LocaleUtils.toLocale(parts[0])
        if (parts.size == 1) return base
        val builder = Locale.Builder().setLocale(base)
        for (modifier in parts[1].split('_')) {
            if (modifier.length == 4 && modifier.all(Char::isLetter)) builder.setScript(modifier)
            else if (modifier.length > 2 && modifier[1] == '-') builder.setExtension(modifier[0], modifier.substring(2))
        }
        return builder.build()
    }
}
