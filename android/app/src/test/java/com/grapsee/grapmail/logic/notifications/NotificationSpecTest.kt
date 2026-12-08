package com.grapsee.grapmail.logic.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The renderer's contract with the backend, on the JVM: what it accepts, what
 * it degrades, and what it refuses outright.
 *
 * The fixture is the first production app-update campaign as JSON (the same
 * document in docs/grapmail-notification-campaigns.md). Each test changes one
 * thing about it, so a failure names the rule that broke, not "the parser".
 */
class NotificationSpecTest {

    private fun envelope(
        config: String = """
            "version": 1,
            "type": "app_update",
            "authority": "grapmail_official",
            "priority": "high",
            "category": "update",
            "presentation": {
              "title": "Immediate update required",
              "body": "Important fixes are available. Please update GrapMail before continuing.",
              "accentColor": "brand",
              "layout": { "style": "auto", "headsUp": true }
            },
            "actions": [
              {
                "id": "update",
                "label": "Update now",
                "icon": "play_store",
                "primary": true,
                "action": { "kind": "open_play_store", "package": "com.grapsee.grapmail" }
              }
            ],
            "grouping": { "key": "app_update", "tag": "app_update" }
        """,
        id: String = "11111111-2222-4333-8444-555555555555",
        exp: Long? = null,
        v: Int = 1,
    ): String = """
        { "v": $v, "id": "$id", ${exp?.let { "\"exp\": $it," } ?: ""} "config": { $config } }
    """.trimIndent()

    private fun parse(json: String, locale: String = "en-US", now: Long = 1_800_000_000): CampaignPayload? {
        val result = CampaignSpecParser.parse(json, locale, now)
        return (result as? CampaignParseResult.Ok)?.payload
    }

    private fun rejected(json: String, locale: String = "en-US", now: Long = 1_800_000_000): String? =
        (CampaignSpecParser.parse(json, locale, now) as? CampaignParseResult.Rejected)?.reason

    @Test
    fun `the production app-update campaign parses with its primary action`() {
        val payload = parse(envelope())!!
        assertEquals("Immediate update required", payload.title)
        assertEquals("app_update", payload.type)
        assertEquals(1, payload.actions.size)
        assertEquals("Update now", payload.actions[0].label)
        assertTrue(payload.actions[0].primary)
        assertEquals(CampaignAction.OpenPlayStore("com.grapsee.grapmail"), payload.actions[0].action)
        assertEquals("app_update", payload.notificationTag)
        assertTrue(payload.isUrgent)
        assertTrue(payload.fallbacks.isEmpty())
    }

    @Test
    fun `a newer schema version is refused, not rendered as v1`() {
        assertEquals("unsupported_version", rejected(envelope(v = 2)))
        assertEquals("unsupported_version", rejected(envelope(config = "\"version\": 2, \"type\": \"app_update\", \"authority\": \"grapmail_official\", \"presentation\": { \"title\": \"x\" }")))
    }

    @Test
    fun `a payload that is not GrapMail official is refused`() {
        assertEquals("not_official", rejected(envelope().replace("grapmail_official", "some_mail_sender")))
    }

    @Test
    fun `an unknown field is a newer contract, refused strictly`() {
        assertEquals("invalid_json", rejected(envelope().replace("\"priority\": \"high\",", "\"priority\": \"high\", \"surprise\": 1,")))
    }

    @Test
    fun `an expired envelope is never shown`() {
        assertEquals("expired", rejected(envelope(exp = 1_799_999_999), now = 1_800_000_000))
    }

    @Test
    fun `an unknown action kind is dropped without losing the known ones`() {
        val payload = parse(envelope(config = """
            "version": 1, "type": "app_update", "authority": "grapmail_official",
            "presentation": { "title": "Update" },
            "actions": [
              { "id": "bad", "label": "Launch", "action": { "kind": "launch_intent" } },
              { "id": "good", "label": "Open", "action": { "kind": "open_screen", "screen": "settings" } }
            ]
        """))!!
        assertEquals(listOf("good"), payload.actions.map { it.id })
        assertEquals(CampaignAction.OpenScreen(NotificationScreen.SETTINGS), payload.actions[0].action)
    }

    @Test
    fun `only https destinations on approved hosts survive`() {
        fun action(kind: String, url: String): CampaignPayload = parse(envelope(config = """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "Hello" },
            "actions": [ { "id": "a", "label": "Open", "action": { "kind": "$kind", "url": "$url" } } ]
        """))!!
        assertTrue(action("open_url", "http://grapsee.com/help").actions.isEmpty())
        assertTrue(action("open_url", "https://evil.example/phish").actions.isEmpty())
        assertTrue(action("open_url", "https://grapsee.com.evil.example/phish").actions.isEmpty())
        assertEquals(CampaignAction.OpenUrl("https://grapsee.com/help"), action("open_url", "https://grapsee.com/help").actions[0].action)
        assertEquals(CampaignAction.OpenUrl("https://play.google.com/store/apps/details?id=x"), action("open_url", "https://play.google.com/store/apps/details?id=x").actions[0].action)
    }

    @Test
    fun `mailbox operations are only accepted on a mail notice`() {
        fun withType(type: String): CampaignPayload = parse(envelope(config = """
            "version": 1, "type": "$type", "authority": "grapmail_official",
            "presentation": { "title": "Hello" },
            "actions": [
              { "id": "archive", "label": "Archive", "action": { "kind": "mail_action", "operation": "archive", "messageId": "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee" } }
            ]
        """))!!
        assertTrue(withType("mail").actions.isNotEmpty())
        assertTrue(withType("app_update").actions.isEmpty())
    }

    @Test
    fun `oversized text is clamped, never cut mid-emoji`() {
        val long = "😀".repeat(200)
        val payload = parse(envelope(config = """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "$long" }
        """))!!
        assertTrue(payload.title.length <= CampaignSpecParser.MAX_TITLE * 2)
        assertTrue(payload.title.codePoints().allMatch { Character.isValidCodePoint(it) })
        assertTrue(payload.title.codePoints().count() <= CampaignSpecParser.MAX_TITLE)
    }

    @Test
    fun `localisation resolves exact locale, base language and fallback`() {
        val config = """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": { "key": "title" }, "body": { "key": "missing", "fallback": "Fallback body" } },
            "localisation": {
              "default": "en",
              "strings": { "en": { "title": "English" }, "ar": { "title": "عربي" }, "ar-EG": { "title": "مصري" } }
            }
        """
        assertEquals("مصري", parse(envelope(config = config), locale = "ar-EG")!!.title)
        assertEquals("عربي", parse(envelope(config = config), locale = "ar-SA")!!.title)
        assertEquals("English", parse(envelope(config = config), locale = "fr")!!.title)
        assertEquals("Fallback body", parse(envelope(config = config), locale = "fr")!!.body)
    }

    @Test
    fun `an unknown layout style falls back to auto and says so`() {
        val payload = parse(envelope(config = """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "Hello", "layout": { "style": "carousel" } }
        """))!!
        assertEquals(LayoutStyle.AUTO, payload.layout.style)
        assertTrue(payload.fallbacks.any { it.startsWith("style:") })
    }

    @Test
    fun `an unknown bundled icon is dropped and an invalid colour degrades`() {
        val payload = parse(envelope(config = """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "Hello", "icon": { "kind": "bundled", "name": "skull" }, "accentColor": "not-a-colour" }
        """))!!
        assertNull(payload.icon)
        assertNull(payload.accentColor)
        assertTrue(payload.fallbacks.any { it.startsWith("asset:") })
        assertTrue(payload.fallbacks.any { it.startsWith("colour:") })
    }

    @Test
    fun `more than three actions keep the first three and record the truncation`() {
        val payload = parse(envelope(config = """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "Hello" },
            "actions": [
              { "id": "a", "label": "A", "action": { "kind": "dismiss" } },
              { "id": "b", "label": "B", "action": { "kind": "dismiss" } },
              { "id": "c", "label": "C", "action": { "kind": "dismiss" } },
              { "id": "d", "label": "D", "action": { "kind": "dismiss" } }
            ]
        """))!!
        assertEquals(3, payload.actions.size)
        assertTrue(payload.fallbacks.contains("actions:truncated"))
    }

    @Test
    fun `a payload above the size ceiling is refused before parsing`() {
        val huge = envelope().replace("\"Immediate update required\"", "\"" + "x".repeat(9000) + "\"")
        assertEquals("payload_too_large", rejected(huge))
    }

    @Test
    fun `a malformed id cannot become a notification tag`() {
        assertEquals("invalid_id", rejected(envelope(id = "../../etc/passwd")))
    }

    @Test
    fun `a bundled play-store icon is accepted for the large icon`() {
        val payload = parse(envelope(config = """
            "version": 1, "type": "app_update", "authority": "grapmail_official",
            "presentation": { "title": "Update", "largeIcon": { "kind": "bundled", "name": "play_store" } }
        """))!!
        assertEquals(CampaignAsset.Bundled("play_store"), payload.largeIcon)
    }

    @Test
    fun `an https image is kept, a plain-http one is not`() {
        fun icon(url: String): CampaignAsset? = parse(envelope(config = """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "Hello", "image": { "kind": "https", "url": "$url" } }
        """))!!.image
        assertEquals(CampaignAsset.Remote("https://cdn.grapsee.com/a.png"), icon("https://cdn.grapsee.com/a.png"))
        assertNull(icon("http://cdn.grapsee.com/a.png"))
    }

    @Test
    fun `spans survive for emphasis and the accessibility description is kept`() {
        val payload = parse(envelope(config = """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": {
              "title": "Hello", "titleStyle": { "emphasis": "bold", "size": "large" },
              "body": "Body", "bodyStyle": { "emphasis": "italic", "size": "small" }
            },
            "accessibility": { "contentDescription": "Reads the announcement" }
        """))!!
        assertEquals(Emphasis.BOLD, payload.titleEmphasis)
        assertEquals(Emphasis.ITALIC, payload.bodyEmphasis)
        assertEquals(TextSize.LARGE, payload.titleSize)
        assertEquals(TextSize.SMALL, payload.bodySize)
        assertEquals("Reads the announcement", payload.contentDescription)
    }

    @Test
    fun `a non-official authority never reaches the renderer`() {
        assertFalse(parse(envelope().replace("grapmail_official", "gmail")) != null)
    }
}
