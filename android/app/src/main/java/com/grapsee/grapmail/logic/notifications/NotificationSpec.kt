package com.grapsee.grapmail.logic.notifications

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * The declarative notification configuration, as the phone reads it.
 *
 * ── THIS FILE IS THE SECURITY BOUNDARY ──────────────────────────────────────
 * The payload arrived over FCM, but FCM proves who sent it, not that the design
 * is sane. Everything here is validated before a single PendingIntent is
 * built: the schema version must be one this build knows, the authority must be
 * GrapMail's own, every action kind must be in [CampaignAction]'s closed enum,
 * URLs must be https and on an approved host, text is clamped, and a config
 * that exceeds a platform limit degrades to what the native layout can draw
 * (recorded in [CampaignPayload.fallbacks]) instead of rendering half-way.
 *
 * No Android type appears here, on purpose: the parser and the allowlist are
 * unit-tested on the JVM, without a phone or a Robolectric shadow.
 *
 * The backend twin is services/shared/src/lib/notification-spec.ts.
 */
object CampaignSpecParser {
    const val SUPPORTED_VERSION = 1
    const val MAX_ENVELOPE_CHARS = 8192
    const val MAX_ENVELOPE_BYTES = 6144
    const val MAX_TITLE = 120
    const val MAX_BODY = 500
    const val MAX_SUBTITLE = 120
    const val MAX_ACTION_LABEL = 40
    const val MAX_ACTIONS = 3
    const val MAX_INBOX_LINES = 6

    private val json = Json { ignoreUnknownKeys = false }

    fun parse(
        envelopeJson: String,
        locale: String = "en",
        nowSeconds: Long = System.currentTimeMillis() / 1000,
    ): CampaignParseResult {
        if (envelopeJson.length > MAX_ENVELOPE_CHARS || envelopeJson.toByteArray(Charsets.UTF_8).size > MAX_ENVELOPE_BYTES) {
            return CampaignParseResult.Rejected("payload_too_large")
        }
        val envelope = try {
            json.decodeFromString(EnvelopeDto.serializer(), envelopeJson)
        } catch (error: SerializationException) {
            return CampaignParseResult.Rejected("invalid_json")
        } catch (error: IllegalArgumentException) {
            return CampaignParseResult.Rejected("invalid_json")
        }
        if (envelope.v != SUPPORTED_VERSION || envelope.config.version != SUPPORTED_VERSION) {
            // A newer config rendered as v1 would silently lose fields. Refusing
            // is the only answer that keeps the contract.
            return CampaignParseResult.Rejected("unsupported_version")
        }
        if (envelope.config.authority != "grapmail_official") {
            return CampaignParseResult.Rejected("not_official")
        }
        if (!SAFE_ID.matches(envelope.id)) return CampaignParseResult.Rejected("invalid_id")
        if (envelope.exp != null && envelope.exp <= nowSeconds) return CampaignParseResult.Rejected("expired")
        return CampaignParseResult.Ok(sanitize(envelope, locale))
    }

    private fun sanitize(envelope: EnvelopeDto, locale: String): CampaignPayload {
        val config = envelope.config
        val localiser = Localiser(locale, config.localisation)
        val fallbacks = mutableListOf<String>()
        val presentation = config.presentation

        fun colour(raw: String?, hexAllowed: Boolean): String? {
            if (raw == null) return null
            if (raw in COLOUR_TOKENS) return raw
            if (hexAllowed && HEX_COLOUR.matches(raw)) return raw.uppercase()
            fallbacks += "colour:$raw"
            return null
        }

        fun asset(raw: AssetDto?): CampaignAsset? = when {
            raw == null -> null
            raw.kind == "bundled" && raw.name != null && raw.name in BundledAssets.ALLOWED -> CampaignAsset.Bundled(raw.name)
            raw.kind == "https" && raw.url != null && NotificationDestinations.isHttpsImage(raw.url) ->
                CampaignAsset.Remote(raw.url)
            else -> { fallbacks += "asset:${raw.kind}"; null }
        }

        val type = config.type.takeIf { it in NOTIFICATION_TYPES } ?: "campaign".also { fallbacks += "type:${config.type}" }
        val title = clamp(localiser.resolve(presentation.title)?.trim().orEmpty(), MAX_TITLE)
            .ifBlank { "GrapMail".also { fallbacks += "title:missing" } }
        val subtitle = localiser.resolve(presentation.subtitle)?.let { clamp(it, MAX_SUBTITLE) }
        val body = localiser.resolve(presentation.body)?.let { clamp(it, MAX_BODY) }
        val inboxLines = presentation.inboxLines
            .mapNotNull { localiser.resolve(it) }
            .take(MAX_INBOX_LINES)
            .map { clamp(it, MAX_TITLE) }

        val layoutDto = presentation.layout
        val layout = CampaignLayout(
            style = when (layoutDto?.style) {
                "big_text" -> LayoutStyle.BIG_TEXT
                "big_picture" -> LayoutStyle.BIG_PICTURE
                "decorated" -> LayoutStyle.DECORATED
                "inbox" -> LayoutStyle.INBOX
                "auto", null -> LayoutStyle.AUTO
                else -> LayoutStyle.AUTO.also { fallbacks += "style:${layoutDto?.style}" }
            },
            collapsedLines = (layoutDto?.collapsedLines ?: 1).coerceIn(1, 3),
            expandedLines = (layoutDto?.expandedLines ?: 4).coerceIn(1, 10),
            alignment = if (layoutDto?.alignment == "center") LayoutAlignment.CENTER else LayoutAlignment.START,
            spacing = when (layoutDto?.spacing) {
                "compact" -> LayoutSpacing.COMPACT
                "comfortable" -> LayoutSpacing.COMFORTABLE
                else -> LayoutSpacing.NORMAL
            },
            headsUp = layoutDto?.headsUp == true,
            showTimestamp = layoutDto?.showTimestamp != false,
        )

        // Mailbox operations are only meaningful on a mail notice; an update or
        // security alert carrying one is either a mistake or an attempt to make
        // a system notice act on a mailbox. Drop it, loudly in the fallbacks.
        val mailboxAllowed = type == "mail"
        val actions = config.actions.asSequence()
            .mapNotNull { button(it, localiser, mailboxAllowed) }
            .take(MAX_ACTIONS)
            .toList()
            .also { kept ->
                if (config.actions.size > kept.size) fallbacks += "actions:truncated"
            }

        val accessibility = config.accessibility
        return CampaignPayload(
            id = envelope.id,
            replaceKey = envelope.replaceKey?.takeIf { SAFE_ID.matches(it) },
            expiresAtEpochSeconds = envelope.exp,
            type = type,
            priority = config.priority?.takeIf { it in setOf("min", "low", "default", "high") } ?: "default",
            category = config.category?.takeIf { it.length <= 20 },
            title = title,
            subtitle = subtitle,
            body = body,
            titleEmphasis = emphasis(presentation.titleStyle),
            bodyEmphasis = emphasis(presentation.bodyStyle),
            titleSize = textSize(presentation.titleStyle),
            bodySize = textSize(presentation.bodyStyle),
            textColor = colour(presentation.textColor, hexAllowed = false),
            accentColor = colour(presentation.accentColor, hexAllowed = true),
            backgroundColor = colour(presentation.backgroundColor, hexAllowed = true),
            icon = asset(presentation.icon),
            largeIcon = asset(presentation.largeIcon),
            thumbnail = asset(presentation.thumbnail),
            image = asset(presentation.image),
            layout = layout,
            inboxLines = inboxLines,
            actions = actions,
            groupKey = config.grouping?.key?.takeIf { SAFE_ID.matches(it) },
            groupTag = config.grouping?.tag?.takeIf { SAFE_ID.matches(it) },
            groupSummary = localiser.resolve(config.grouping?.summary)?.let { clamp(it, MAX_SUBTITLE) },
            groupAlertMode = config.grouping?.alertMode?.takeIf { it in setOf("all", "children", "summary") },
            accessibilityLabel = localiser.resolve(accessibility?.label)?.let { clamp(it, 200) },
            contentDescription = localiser.resolve(accessibility?.contentDescription)?.let { clamp(it, 300) },
            actionDescriptions = accessibility?.actionDescriptions.orEmpty()
                .mapNotNull { (id, value) -> localiser.resolve(value)?.let { id to clamp(it, MAX_ACTION_LABEL) } }
                .toMap(),
            fallbacks = fallbacks.toList(),
        )
    }

    private fun emphasis(dto: EmphasisDto?): Emphasis = when (dto?.emphasis) {
        "bold" -> Emphasis.BOLD
        "italic" -> Emphasis.ITALIC
        else -> Emphasis.NORMAL
    }

    private fun textSize(dto: EmphasisDto?): TextSize = when (dto?.size) {
        "small" -> TextSize.SMALL
        "large" -> TextSize.LARGE
        else -> TextSize.MEDIUM
    }

    private fun button(dto: ActionDto, localiser: Localiser, mailboxAllowed: Boolean): CampaignButton? {
        if (!SAFE_ID.matches(dto.id)) return null
        val label = clamp(localiser.resolve(dto.label)?.trim().orEmpty(), MAX_ACTION_LABEL).ifBlank { return null }
        val action = when (dto.action.kind) {
            "open_play_store" -> dto.action.packageName
                ?.takeIf { PLAY_PACKAGE.matches(it) && it.length <= 200 }
                ?.let { CampaignAction.OpenPlayStore(it) }
                ?: CampaignAction.OpenPlayStore(null)
            "open_screen" -> dto.action.screen?.let(NotificationScreen::fromWire)?.let { CampaignAction.OpenScreen(it) }
            "open_url" -> dto.action.url
                ?.takeIf { NotificationDestinations.isApprovedAction(it) }
                ?.let { CampaignAction.OpenUrl(it) }
            "open_mail" -> dto.action.messageId
                ?.takeIf { MAIL_ID.matches(it) && mailboxAllowed }
                ?.let { CampaignAction.OpenMail(it) }
            "mail_action" -> dto.action.messageId
                ?.takeIf { MAIL_ID.matches(it) && mailboxAllowed }
                ?.let { id ->
                    when (dto.action.operation) {
                        "archive" -> CampaignAction.MailboxOperation(MailboxOperation.ARCHIVE, id)
                        "read" -> CampaignAction.MailboxOperation(MailboxOperation.READ, id)
                        else -> null
                    }
                }
            "dismiss" -> CampaignAction.Dismiss
            "acknowledge" -> CampaignAction.Acknowledge(dto.action.eventId?.takeIf { SAFE_ID.matches(it) })
            else -> null
        } ?: return null
        return CampaignButton(
            id = dto.id,
            label = label,
            icon = dto.icon?.takeIf { it in BundledAssets.ALLOWED },
            primary = dto.primary,
            authenticationRequired = dto.authenticationRequired,
            action = action,
        )
    }

    /** Clamp by code point so a long emoji is never cut into half a surrogate pair. */
    internal fun clamp(value: String, max: Int): String {
        if (value.length <= max) return value
        var index = 0
        var count = 0
        while (index < value.length && count < max) {
            index += Character.charCount(value.codePointAt(index))
            count++
        }
        return value.substring(0, index)
    }

    private val SAFE_ID = Regex("^[A-Za-z0-9_.:-]{1,64}$")
    private val MAIL_ID = Regex("^[0-9a-fA-F-]{8,64}$")
    private val PLAY_PACKAGE = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
    private val HEX_COLOUR = Regex("^#[0-9a-fA-F]{6}$")
    private val COLOUR_TOKENS = setOf(
        "auto", "brand", "accent", "primary", "secondary", "muted", "on_accent",
        "danger", "success", "warning", "surface",
    )
    private val NOTIFICATION_TYPES = setOf(
        "mail", "app_update", "product_announcement", "security_alert", "maintenance",
        "feature_intro", "service_announcement", "rich_media", "campaign",
    )
}

// ── the sanitised result the renderer draws ────────────────────────────────

data class CampaignPayload(
    val id: String,
    val replaceKey: String?,
    val expiresAtEpochSeconds: Long?,
    val type: String,
    val priority: String,
    val category: String?,
    val title: String,
    val subtitle: String?,
    val body: String?,
    val titleEmphasis: Emphasis,
    val bodyEmphasis: Emphasis,
    val titleSize: TextSize,
    val bodySize: TextSize,
    val textColor: String?,
    val accentColor: String?,
    val backgroundColor: String?,
    val icon: CampaignAsset?,
    val largeIcon: CampaignAsset?,
    val thumbnail: CampaignAsset?,
    val image: CampaignAsset?,
    val layout: CampaignLayout,
    val inboxLines: List<String>,
    val actions: List<CampaignButton>,
    val groupKey: String?,
    val groupTag: String?,
    val groupSummary: String?,
    val groupAlertMode: String?,
    val accessibilityLabel: String?,
    val contentDescription: String?,
    val actionDescriptions: Map<String, String>,
    /** What had to be degraded to fit the platform, for the diagnostics log. */
    val fallbacks: List<String>,
) {
    /** The tag the NotificationManager replaces on: a replacement campaign
     *  shares it, so the old notice disappears instead of stacking. */
    val notificationTag: String get() = groupTag ?: replaceKey ?: id

    val isUrgent: Boolean get() = priority == "high" || layout.headsUp
}

data class CampaignButton(
    val id: String,
    val label: String,
    val icon: String?,
    val primary: Boolean,
    val authenticationRequired: Boolean,
    val action: CampaignAction,
)

/** The closed action vocabulary. The device builds every Intent from these
 *  values; nothing in the payload names a class, an action string or a scheme. */
sealed interface CampaignAction {
    data class OpenPlayStore(val packageName: String?) : CampaignAction
    data class OpenScreen(val screen: NotificationScreen) : CampaignAction
    data class OpenUrl(val url: String) : CampaignAction
    data class OpenMail(val messageId: String) : CampaignAction
    data object Dismiss : CampaignAction
    data class Acknowledge(val eventId: String?) : CampaignAction
    data class MailboxOperation(val operation: MailboxOperation, val messageId: String) : CampaignAction
}

enum class MailboxOperation { ARCHIVE, READ }

/** Screens an official notification may open. Each maps to an existing route
 *  in MainActivity; an unknown name is not a screen. */
enum class NotificationScreen(val wire: String) {
    INBOX("inbox"),
    SCHEDULED("scheduled"),
    SUBSCRIPTIONS("subscriptions"),
    COMPOSE("compose"),
    SECURITY("security"),
    SETTINGS("settings"),
    ACCOUNT("account");

    companion object {
        fun fromWire(value: String): NotificationScreen? = entries.firstOrNull { it.wire == value }
    }
}

sealed interface CampaignAsset {
    data class Bundled(val name: String) : CampaignAsset
    data class Remote(val url: String) : CampaignAsset
}

data class CampaignLayout(
    val style: LayoutStyle,
    val collapsedLines: Int,
    val expandedLines: Int,
    val alignment: LayoutAlignment,
    val spacing: LayoutSpacing,
    val headsUp: Boolean,
    val showTimestamp: Boolean,
)

enum class LayoutStyle { AUTO, BIG_TEXT, BIG_PICTURE, DECORATED, INBOX }
enum class LayoutAlignment { START, CENTER }
enum class LayoutSpacing { COMPACT, NORMAL, COMFORTABLE }
enum class Emphasis { NORMAL, BOLD, ITALIC }
enum class TextSize { SMALL, MEDIUM, LARGE }

sealed interface CampaignParseResult {
    data class Ok(val payload: CampaignPayload) : CampaignParseResult
    data class Rejected(val reason: String) : CampaignParseResult
}

/** Drawables the app actually bundles; a config can name one of these and
 *  nothing else. The renderer maps the name to an R.drawable. */
object BundledAssets {
    val ALLOWED = setOf(
        "notification", "app", "play_store", "mail", "security", "update",
        "maintenance", "announcement", "feature", "rich_media", "warning", "check",
    )
}

/**
 * The destinations an action may open. Exact GrapMail hosts (and their
 * subdomains) plus Google Play. Nothing else: a signed payload is trusted to be
 * GrapMail's, not to send the person anywhere.
 */
object NotificationDestinations {
    // Exact hosts. A subdomain is deliberately not enough: a dangling
    // subdomain is a classic takeover, and "grapsee.com.evil.example" is not
    // Grapsee's even though it ends with the name.
    private val HOSTS = setOf("grapsee.com", "www.grapsee.com", "play.google.com")
    private const val MAX_URL = 500

    fun isApprovedAction(raw: String): Boolean = isApproved(raw, image = false)
    fun isHttpsImage(raw: String): Boolean = isApproved(raw, image = true)

    private fun isApproved(raw: String, image: Boolean): Boolean {
        if (raw.length > MAX_URL || raw.startsWith("//")) return false
        val uri = runCatching { java.net.URI(raw) }.getOrNull() ?: return false
        if (uri.scheme?.equals("https", ignoreCase = true) != true) return false
        if (uri.userInfo != null || uri.host == null) return false
        if (uri.port != -1 && uri.port != 443) return false
        if (image) return true // images: any https host, https is the policy
        return uri.host.lowercase() in HOSTS
    }
}

/**
 * One text field: a literal, or a key into the campaign's own localisation map.
 * Resolution is exact locale, then base language, then the config's default,
 * then the field's fallback - identical to the backend's resolveText so the
 * admin preview and the phone never disagree.
 */
internal class Localiser(private val locale: String, private val localisation: LocalisationDto?) {
    fun resolve(text: LocalizedText?): String? {
        if (text == null) return null
        text.literal?.let { return it }
        val key = text.key ?: return text.fallback
        val strings = localisation?.strings ?: return text.fallback
        val candidates = listOf(locale, locale.substringBefore('-'), localisation?.default ?: "en")
        for (candidate in candidates) {
            strings[candidate]?.get(key)?.let { return it }
            strings[candidate.substringBefore('-')]?.get(key)?.let { return it }
        }
        return text.fallback
    }
}

// ── wire models (strict: an unknown field is a newer contract, not noise) ──

@Serializable(with = LocalizedTextSerializer::class)
data class LocalizedText(val literal: String? = null, val key: String? = null, val fallback: String? = null)

object LocalizedTextSerializer : KSerializer<LocalizedText> {
    override val descriptor = PrimitiveSerialDescriptor("LocalizedText", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): LocalizedText {
        val input = decoder as? JsonDecoder ?: throw SerializationException("LocalizedText needs JSON")
        return when (val element = input.decodeJsonElement()) {
            is JsonPrimitive -> LocalizedText(literal = element.content)
            is JsonObject -> LocalizedText(
                key = element["key"]?.jsonPrimitive?.contentOrNull,
                fallback = element["fallback"]?.jsonPrimitive?.contentOrNull,
            )
            else -> throw SerializationException("LocalizedText must be a string or an object")
        }
    }

    override fun serialize(encoder: Encoder, value: LocalizedText) {
        encoder.encodeString(value.literal ?: value.key ?: value.fallback ?: "")
    }
}

@Serializable
internal data class EnvelopeDto(
    val v: Int,
    val id: String,
    val iat: Long? = null,
    val exp: Long? = null,
    val replaceKey: String? = null,
    val config: ConfigDto,
)

@Serializable
internal data class ConfigDto(
    val version: Int,
    val type: String,
    val authority: String,
    val priority: String? = null,
    val category: String? = null,
    val presentation: PresentationDto,
    val actions: List<ActionDto> = emptyList(),
    val grouping: GroupingDto? = null,
    val schedule: ScheduleDto? = null,
    val localisation: LocalisationDto? = null,
    val accessibility: AccessibilityDto? = null,
)

@Serializable
internal data class PresentationDto(
    val title: LocalizedText,
    val subtitle: LocalizedText? = null,
    val body: LocalizedText? = null,
    val titleStyle: EmphasisDto? = null,
    val bodyStyle: EmphasisDto? = null,
    val textColor: String? = null,
    val accentColor: String? = null,
    val backgroundColor: String? = null,
    val icon: AssetDto? = null,
    val largeIcon: AssetDto? = null,
    val thumbnail: AssetDto? = null,
    val image: AssetDto? = null,
    val layout: LayoutDto? = null,
    val inboxLines: List<LocalizedText> = emptyList(),
)

@Serializable
internal data class EmphasisDto(val emphasis: String? = null, val size: String? = null)

@Serializable
internal data class AssetDto(val kind: String, val name: String? = null, val url: String? = null)

@Serializable
internal data class LayoutDto(
    val style: String? = null,
    val collapsedLines: Int? = null,
    val expandedLines: Int? = null,
    val alignment: String? = null,
    val spacing: String? = null,
    val headsUp: Boolean? = null,
    val showTimestamp: Boolean? = null,
)

@Serializable
internal data class ActionDto(
    val id: String,
    val label: LocalizedText,
    val icon: String? = null,
    val primary: Boolean = false,
    val authenticationRequired: Boolean = false,
    val action: ActionBodyDto,
)

@Serializable
internal data class ActionBodyDto(
    val kind: String,
    @SerialName("package") val packageName: String? = null,
    val screen: String? = null,
    val url: String? = null,
    val messageId: String? = null,
    val operation: String? = null,
    val eventId: String? = null,
)

@Serializable
internal data class GroupingDto(
    val key: String? = null,
    val tag: String? = null,
    val summary: LocalizedText? = null,
    val alertMode: String? = null,
)

@Serializable
internal data class ScheduleDto(val sendAt: String? = null, val expiresAt: String? = null, val replaceKey: String? = null)

@Serializable
internal data class LocalisationDto(
    val default: String,
    val strings: Map<String, Map<String, String>> = emptyMap(),
)

@Serializable
internal data class AccessibilityDto(
    val label: LocalizedText? = null,
    val contentDescription: LocalizedText? = null,
    val actionDescriptions: Map<String, LocalizedText> = emptyMap(),
)
