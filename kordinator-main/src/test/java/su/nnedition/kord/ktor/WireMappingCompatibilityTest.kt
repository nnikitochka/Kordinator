package su.nnedition.kord.ktor

import kotlinx.serialization.json.Json
import su.nnedition.kord.api.module.admin.settings.GeneralSettingsPayload
import su.nnedition.kord.api.module.user.profile.UserSettingsVisibility
import su.nnedition.kord.api.support.toCommand
import su.nnedition.kord.api.support.toDomain
import su.nnedition.kord.api.support.toNullableResponse
import su.nnedition.kord.api.support.toResponse
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.audit.AuditEventPage
import su.nnedition.kord.audit.AuditEventRecord
import su.nnedition.kord.audit.AuditResult
import su.nnedition.kord.audit.EventJournalArchiveSettings
import su.nnedition.kord.audit.InitiatorType
import su.nnedition.kord.audit.UnavailableArchiveRange
import su.nnedition.kord.command.GeneralSettingsCommand
import su.nnedition.kord.domain.CoverArtSource
import su.nnedition.kord.domain.metadata.MetadataIssue
import su.nnedition.kord.domain.metadata.MetadataIssuePage
import su.nnedition.kord.domain.metadata.MetadataIssueType
import su.nnedition.kord.domain.user.UserSettings
import su.nnedition.kord.service.ArtworkSearchResult
import su.nnedition.kord.service.DatabaseService
import su.nnedition.kord.service.EmbeddedArtworkResult
import su.nnedition.kord.service.VideoPlaybackSession
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WireMappingCompatibilityTest {
    private val json = Json { encodeDefaults = true }

    private inline fun <reified A, reified B> assertSameWire(before: A, after: B) {
        assertEquals(json.parseToJsonElement(json.encodeToString(before)), json.parseToJsonElement(json.encodeToString(after)))
    }

    @Test
    fun generalSettingsRoundTripPreservesAllFieldsAndEnumValues() {
        assertSameWire(GeneralSettingsCommand(), GeneralSettingsPayload())
        for (source in CoverArtSource.entries) {
            val old = GeneralSettingsCommand().apply {
                musicFileTypes = "mp3,flac"
                videoFileTypes = "mp4"
                coverArtFileTypes = "jpg,png"
                coverArtSource = source
                coverArtQuality = 77
                coverArtConcurrency = 3
                index = "A,B,C"
                ignoredArticles = "the,a"
                genreSeparators = ";"
                shortcuts = "folder"
                sortAlbumsByYear = true
                gettingStartedEnabled = true
                welcomeTitle = "Привет"
                welcomeSubtitle = "Музыка"
                welcomeMessage = "Текст"
                loginMessage = "Вход"
                sessionDuration = "30d"
            }
            val response = old.toResponse()
            assertSameWire(old, response)
            assertSameWire(old, response.toCommand())
        }
    }

    @Test
    fun visibilityDecodingPreservesReplacementDefaultsAndExplicitFlags() {
        for (raw in listOf("{}", """{"trackNumberVisible":true,"artistVisible":false}""", """{
            "trackNumberVisible":true,"discNumberVisible":true,"artistVisible":false,"albumArtistVisible":true,
            "albumVisible":false,"genreVisible":true,"yearVisible":true,"bitRateVisible":true,"durationVisible":false,
            "formatVisible":true,"fileSizeVisible":true,"headerVisible":true,"playCountVisible":true,
            "lastPlayedVisible":true,"createdVisible":true,"changedVisible":true,"lastScannedVisible":true,"entryTypeVisible":true
        }""")) {
            val previous = json.decodeFromString<UserSettings.Visibility>(raw)
            val dto = json.decodeFromString<UserSettingsVisibility>(raw)
            assertSameWire(previous, dto)
            assertSameWire(previous, dto.toDomain())
            assertSameWire(previous, previous.toResponse())
        }
    }

    @Test
    fun mediaAndOperationResponsesMatchPreviouslySerializedTypes() {
        val artwork = ArtworkSearchResult("https://example.invalid/art.jpg", "Исполнитель", "Альбом")
        val embedded = EmbeddedArtworkResult(42)
        val playback = VideoPlaybackSession("session", 9, "/playlist", "2026-01-02T03:04:05Z")
        val status = DatabaseService.OperationStatus(4_000_000_001, false, true, "Ошибка")
        val issue = MetadataIssue(7, 8, 9, "путь.flac", "Название", null, "Альбом", null, "1999-03", MetadataIssueType.entries)
        val issues = MetadataIssuePage(listOf(issue), 10, 20, true)
        val archive = EventJournalArchiveSettings("/synthetic", 90, "/default", null, "SUCCESS", "Готово", false)
        assertSameWire(artwork, artwork.toResponse())
        assertSameWire(embedded, embedded.toResponse())
        assertSameWire(playback, playback.toResponse())
        assertSameWire(status, status.toResponse())
        assertNull((null as DatabaseService.OperationStatus?).toNullableResponse())
        assertSameWire(issues, issues.toResponse())
        assertSameWire(archive, archive.toResponse())
    }

    @Test
    fun auditMappingKeepsStringIdentifiersNullsAndUnavailableRanges() {
        val record = AuditEventRecord(4_000_000_001, AuditEvent(
            category = "settings", action = "changed", initiatorType = InitiatorType.USER,
            initiatorId = "1", initiatorName = "Имя", targetType = "server", result = AuditResult.SUCCESS,
            details = mapOf("scope" to "local"), occurredAt = Instant.parse("2026-01-01T00:00:00Z"),
        ))
        val page = AuditEventPage(listOf(record), "cursor", listOf(UnavailableArchiveRange("from", "to")))
        val expected = """{"events":[{"id":"4000000001","occurredAt":"2026-01-01T00:00:00Z",
            "category":"settings","action":"changed","initiatorType":"USER","initiatorId":"1","initiatorName":"Имя",
            "targetType":"server","targetId":null,"targetName":null,"result":"SUCCESS","summary":null,
            "details":{"scope":"local"},"operationId":null}],"nextCursor":"cursor",
            "unavailableArchives":[{"from":"from","to":"to"}]}"""
        assertEquals(json.parseToJsonElement(expected), json.parseToJsonElement(json.encodeToString(page.toResponse())))
    }
}
