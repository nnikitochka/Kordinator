package su.nnedition.kord.serialization

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import org.junit.jupiter.api.Test
import su.nnedition.kord.domain.user.UserSettings
import su.nnedition.kord.domain.TranscodeScheme
import su.nnedition.kord.domain.MediaLibraryStatistics
import su.nnedition.kord.util.Util
import java.time.Instant
import java.util.Locale
import kotlin.test.*

class SerializationCompatibilityTest {
    @Test fun readsPreviouslyPersistedSettingsAndPreservesTheirJsonShape() {
        val original = UserSettings("alice").apply {
            locale = Locale.forLanguageTag("ru-RU")
            changed = Instant.parse("2026-02-27T12:34:56.123456789Z")
            themeId = "dark"
            transcodeScheme = TranscodeScheme.MAX_192
            mainVisibility.yearVisible = true
        }
        val jackson = ObjectMapper().findAndRegisterModules()
        val previousJson = jackson.writeValueAsString(original)
        val loaded = requireNotNull(Util.fromJson<UserSettings>(previousJson))
        assertEquals(original.locale, loaded.locale)
        assertEquals(original.changed, loaded.changed)
        assertEquals(original.transcodeScheme, loaded.transcodeScheme)
        assertTrue(loaded.mainVisibility.yearVisible)
        assertEquals(jackson.readTree(previousJson), jackson.readTree(Util.toJson(loaded)))
        val extra = KordinatorJson.storage.parseToJsonElement(previousJson).jsonObject.toMutableMap()
        extra["obsoleteSetting"] = JsonPrimitive(true)
        assertNotNull(Util.fromJson<UserSettings>(JsonObject(extra).toString()))
    }

    @Test fun persistedLocalesKeepScriptsRegionsAndExtensions() {
        val jackson = ObjectMapper().findAndRegisterModules()
        val locales = listOf(Locale.ROOT) + listOf(
            "ru-RU", "sr-Latn-RS", "zh-Hans", "zh-Hant", "en-u-nu-latn",
            "en-US-a-foo-u-nu-thai", "abcd-US",
        ).map(Locale::forLanguageTag)
        for (locale in locales) {
            val original = UserSettings("alice").apply { this.locale = locale }
            val loaded = requireNotNull(Util.fromJson<UserSettings>(jackson.writeValueAsString(original)))
            assertEquals(locale, loaded.locale)
            val rewritten = KordinatorJson.storage.encodeToString(original)
            assertEquals(locale, KordinatorJson.storage.decodeFromString<UserSettings>(rewritten).locale)
        }
        assertEquals(Locale.forLanguageTag("zh-Hans"), KordinatorJson.storage.decodeFromString(
            LocaleJsonSerializer, "\"zh__#Hans\"",
        ))
        assertEquals(Locale.forLanguageTag("en-US-a-foo-u-nu-thai"), KordinatorJson.storage.decodeFromString(
            LocaleJsonSerializer, "\"en_US_#a-foo-u-nu-thai\"",
        ))
        assertEquals("\"ru_RU\"", KordinatorJson.storage.encodeToString(
            LocaleJsonSerializer, Locale.forLanguageTag("ru-RU"),
        ))
    }

    @Test fun oldLuceneMetadataRetainsNanosecondsAndCounters() {
        val statistics = MediaLibraryStatistics().apply {
            setScanDate(Instant.parse("2026-02-27T12:34:56.123456789Z"))
            setArtistCount(2)
            setTotalLengthInBytes(4_000_000_001)
            setTotalDurationInSeconds(123.456)
        }
        val jackson = ObjectMapper().findAndRegisterModules()
        val old = jackson.convertValue(statistics, object : TypeReference<Map<String, String>>() {})
        assertEquals(statistics, IndexStatisticsJson.decode(old))
        assertEquals(old, IndexStatisticsJson.encode(statistics))
    }

    @Serializable
    private data class Timestamp(@Serializable(with = InstantJsonSerializer::class) val at: Instant)

    @Test fun numericTimestampsRoundTripBeforeAndAfterTheEpochWithoutRounding() {
        for (instant in listOf(Instant.ofEpochSecond(-1, 123456789), Instant.ofEpochSecond(0, 1),
            Instant.parse("2026-02-27T12:34:56.999999999Z"))) {
            val encoded = KordinatorJson.storage.encodeToString(Timestamp(instant))
            assertEquals(instant, KordinatorJson.storage.decodeFromString<Timestamp>(encoded).at)
        }
    }

    @Test fun externalJsonValuesKeepPrimitivesAndNestedObjects() {
        val original = mapOf("flag" to true, "list" to listOf(1L, "text", null), "nested" to mapOf("value" to 2.5))
        val expected = jacksonObjectMapper().readTree(jacksonObjectMapper().writeValueAsString(original))
        assertEquals(expected, jacksonObjectMapper().readTree(original.toJsonValue().toString()))
        assertEquals(original, KordinatorJson.storage.parseToJsonElement(expected.toString()).toPlainValue())
    }
}
