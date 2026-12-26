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

    override fun serialize(encoder: Encoder, value: Locale) {
        val legacy = value.toString()
        // Для простых локалей сохраняем прежний формат, для остальных используем BCP 47.
        val compatible = value.script.isEmpty() && !value.hasExtensions() && try {
            LocaleUtils.toLocale(legacy) == value
        } catch (_: IllegalArgumentException) {
            false
        }
        encoder.encodeString(if (compatible) legacy else value.toLanguageTag())
    }

    override fun deserialize(decoder: Decoder): Locale {
        val value = decoder.decodeString()
        if ('_' !in value && value.isNotEmpty()) {
            val tag = Locale.forLanguageTag(value)
            if ('-' in value || tag.toLanguageTag().equals(value, true)) return tag
        }

        // Старые Java-формы включают ru_RU, zh__#Hans и расширения после _#.
        val parts = value.split("_#", limit = 2)
        val rawBase = if (parts.size == 2) parts[0].removeSuffix("_") else parts[0]
        val base = try {
            LocaleUtils.toLocale(rawBase)
        } catch (_: IllegalArgumentException) {
            val fields = rawBase.split('_', limit = 3)
            Locale.Builder()
                .setLanguage(fields[0])
                .setRegion(fields.getOrElse(1) { "" })
                .setVariant(fields.getOrElse(2) { "" })
                .build()
        }
        if (parts.size == 1) return base
        val builder = Locale.Builder().setLocale(base)
        for (modifier in parts[1].split('_')) {
            if (modifier.length == 4 && modifier.all(Char::isLetter)) {
                builder.setScript(modifier)
            } else if (modifier.length > 2 && modifier[1] == '-') {
                val extensions = Locale.Builder().setLanguageTag("und-$modifier").build()
                for (key in extensions.extensionKeys) {
                    builder.setExtension(key, extensions.getExtension(key))
                }
            }
        }
        return builder.build()
    }
}
