package com.grapsee.grapmail.logic.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.grapsee.grapmail.R
import com.grapsee.grapmail.ui.theme.GrapMailColors
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Base64
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Renders an official campaign payload as a native notification.
 *
 * ── THE PATH ───────────────────────────────────────────────────────────────
 * Only FirebaseMessagingService.onMessageReceived calls [handle] (PushService).
 * A data-only FCM message arrives here in foreground, background and after
 * process death alike, because FCM starts the service. The envelope is
 * signature-checked first, parsed by [CampaignSpecParser] second, and only then
 * drawn - the config never decides an Intent or a class, only which of the
 * allowlisted actions a button names ([CampaignActionReceiver] builds it).
 *
 * ── TWO RENDERINGS, ONE FALLBACK ───────────────────────────────────────────
 * The native styles (BigText / BigPicture / Inbox) are the default: the
 * platform and every OEM already know how to draw them, in every theme, at
 * every font scale. The RemoteViews path is used only when the config asks for
 * `decorated`, where the design needs GrapMail's own arrangement. Anything the
 * platform cannot draw - an unknown field value, too many actions, oversized
 * text - was already degraded by the parser, which records what it changed in
 * `fallbacks`; if even the custom layout is unavailable the native BigText
 * style is the fallback, never an empty notification.
 *
 * ── PRIVACY ───────────────────────────────────────────────────────────────
 * The content is GrapMail's own announcement, not mail, but the lock screen is
 * still a public place. The visibility follows the device: a secure lock gets
 * VISIBILITY_PRIVATE (title only), an unsecured one may show the body. A
 * security alert is always private. The channel's own importance decides sound
 * and DND, exactly as the person configured it - nothing here bypasses it.
 */
object CampaignNotifications {
    private const val TAG = "GrapMailCampaign"
    const val CHANNEL_ANNOUNCEMENTS = "grapmail-announcements"
    const val CHANNEL_ANNOUNCEMENTS_URGENT = "grapmail-announcements-urgent"
    const val CHANNEL_ANNOUNCEMENTS_SILENT = "grapmail-announcements-silent"

    private const val NOTIFICATION_ID = 4400
    private const val PREFS = "grapmail-campaign-notifications"
    private const val SEEN = "seen"
    private const val SEEN_MAX = 100
    private const val MAX_PAYLOAD_CHARS = 6000
    private const val MAX_IMAGE_BYTES = 512 * 1024

    private val imageClient = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(3, TimeUnit.SECONDS).readTimeout(3, TimeUnit.SECONDS).build()

    /** The channels, created idempotently. Three, so the person can mute
     *  product news without muting a required update: the OS owns the answer
     *  after creation and this app never changes a channel's importance. */
    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL_ANNOUNCEMENTS,
            context.getString(R.string.notif_campaign_channel),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_campaign_channel_desc)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        })
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL_ANNOUNCEMENTS_URGENT,
            context.getString(R.string.notif_campaign_channel_urgent),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notif_campaign_channel_urgent_desc)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        })
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL_ANNOUNCEMENTS_SILENT,
            context.getString(R.string.notif_campaign_channel_silent),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notif_campaign_channel_silent_desc)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        })
    }

    /** Whether the app may post at all: the runtime permission on 13+, the
     *  app-level switch before it. A channel the person muted is checked
     *  per-notification in [handle]. */
    fun allowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.areNotificationsEnabled()
    }

    /**
     * The entry point from PushService. Returns true when a notification was
     * posted (or replaced) by this call. Never throws.
     */
    fun handle(context: Context, data: Map<String, String>): Boolean {
        if (data["type"] != "grapmail.notification") return false
        val version = data["v"] ?: "1"
        if (version != CampaignSpecParser.SUPPORTED_VERSION.toString()) {
            Log.i(TAG, "ignored: unsupported transport version $version")
            return false
        }
        val payloadText = data["payload"]?.takeIf { it.isNotEmpty() && it.length <= MAX_PAYLOAD_CHARS } ?: run {
            Log.i(TAG, "ignored: missing payload")
            return false
        }
        val signature = data["sig"].orEmpty().take(200)
        val key = context.getString(R.string.notification_authority_public_key)
        if (NotificationAuthority.isConfigured(key)) {
            if (!NotificationAuthority.verify(payloadText, signature, key)) {
                // A configured build refuses anything it cannot prove GrapMail sent.
                Log.w(TAG, "ignored: signature did not verify")
                return false
            }
            val kid = NotificationAuthority.keyId(key)
            if (!data["kid"].isNullOrEmpty() && kid != null && data["kid"] != kid) {
                Log.w(TAG, "ignored: signed by an unknown key")
                return false
            }
        }
        // No bundled key yet: the FCM channel binding (non-exported service,
        // server-held Firebase credentials) is the authority the brief allows.

        val envelopeJson = try {
            String(Base64.getUrlDecoder().decode(payloadText), Charsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            Log.i(TAG, "ignored: payload is not base64url")
            return false
        }
        val locale = context.resources.configuration.locales.get(0)?.toLanguageTag() ?: "en"
        val parsed = CampaignSpecParser.parse(envelopeJson, locale)
        val payload = when (parsed) {
            is CampaignParseResult.Rejected -> {
                Log.i(TAG, "ignored: ${parsed.reason}")
                return false
            }
            is CampaignParseResult.Ok -> parsed.payload
        }
        if (payload.fallbacks.isNotEmpty()) Log.i(TAG, "degraded: ${payload.fallbacks.joinToString(",")}")

        val seen = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(SEEN, null).orEmpty().split(' ').filter { it.isNotEmpty() }
        if (payload.id in seen) {
            Log.i(TAG, "ignored: campaign already shown")
            return false
        }

        ensureChannels(context)
        if (!allowed(context)) {
            Log.i(TAG, "held: notifications are not allowed")
            return false
        }
        val channel = channelFor(payload)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager?.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) {
                Log.i(TAG, "held: channel $channel is blocked")
                return false
            }
        }

        return try {
            NotificationManagerCompat.from(context).notify(payload.notificationTag, NOTIFICATION_ID, build(context, payload, null))
            markSeen(context, payload.id)
            fetchImage(context, payload)
            true
        } catch (error: SecurityException) {
            Log.w(TAG, "post refused: ${error.javaClass.simpleName}")
            false
        }
    }

    /** The channel follows the priority the config asked for; the person's
     *  channel settings then decide sound, vibration and DND. */
    private fun channelFor(payload: CampaignPayload): String = when {
        payload.isUrgent -> CHANNEL_ANNOUNCEMENTS_URGENT
        payload.priority == "low" || payload.priority == "min" -> CHANNEL_ANNOUNCEMENTS_SILENT
        else -> CHANNEL_ANNOUNCEMENTS
    }

    private fun markSeen(context: Context, id: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ids = prefs.getString(SEEN, null).orEmpty().split(' ').filter { it.isNotEmpty() && it != id }
        prefs.edit().putString(SEEN, (ids + id).takeLast(SEEN_MAX).joinToString(" ")).apply()
    }

    /** Draw now with the bundled icon; fetch a remote one and redraw quietly. */
    private fun fetchImage(context: Context, payload: CampaignPayload) {
        val remote = listOfNotNull(payload.image, payload.largeIcon, payload.thumbnail)
            .filterIsInstance<CampaignAsset.Remote>()
            .firstOrNull() ?: return
        val app = context.applicationContext
        com.grapsee.grapmail.logic.PushSync.scope.launch {
            val bitmap = withTimeoutOrNull(4_000) { download(remote.url) } ?: return@launch
            runCatching {
                NotificationManagerCompat.from(app)
                    .notify(payload.notificationTag, NOTIFICATION_ID, build(app, payload, bitmap))
            }
        }
    }

    private fun download(url: String): Bitmap? {
        if (!NotificationDestinations.isHttpsImage(url)) return null
        val response = imageClient.newCall(Request.Builder().url(url).header("accept", "image/*").build()).execute()
        response.use {
            if (!it.isSuccessful) return null
            val type = it.header("content-type").orEmpty()
            if (!type.startsWith("image/")) return null
            val stream = it.body?.byteStream() ?: return null
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            while (buffer.size() < MAX_IMAGE_BYTES) {
                val read = stream.read(chunk, 0, minOf(chunk.size, MAX_IMAGE_BYTES - buffer.size()))
                if (read <= 0) break
                buffer.write(chunk, 0, read)
            }
            val bytes = buffer.toByteArray()
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 1024 || bounds.outHeight / sample > 1024) sample *= 2
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    // ── drawing ────────────────────────────────────────────────────────────

    private fun build(context: Context, payload: CampaignPayload, image: Bitmap?): Notification {
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val colours = CampaignColours(dark, payload)
        val style = payload.layout.style
        val secureLock = context.getSystemService(android.app.KeyguardManager::class.java)
            ?.isDeviceSecure == true
        val privateContent = secureLock || payload.type == "security_alert" || payload.type == "mail"

        val builder = NotificationCompat.Builder(context, channelFor(payload))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(payload.title)
            .setContentText(payload.body ?: payload.subtitle ?: "")
            .setSubText(payload.subtitle)
            .setColor(colours.accent)
            .setCategory(category(payload))
            .setPriority(priority(payload))
            .setVisibility(if (privateContent) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setShowWhen(payload.layout.showTimestamp)
            .setWhen(System.currentTimeMillis())
            .setAllowSystemGeneratedContextualActions(false)

        payload.expiresAtEpochSeconds?.let { expires ->
            val remaining = expires * 1000 - System.currentTimeMillis()
            if (remaining > 0) builder.setTimeoutAfter(remaining)
        }
        payload.groupKey?.let { key ->
            builder.setGroup("grapmail.campaign.$key")
            builder.setGroupAlertBehavior(when (payload.groupAlertMode) {
                "children" -> NotificationCompat.GROUP_ALERT_CHILDREN
                "summary" -> NotificationCompat.GROUP_ALERT_SUMMARY
                else -> NotificationCompat.GROUP_ALERT_ALL
            })
        }

        // The custom RemoteViews layout is the "decorated" request; every other
        // style is the platform's own, which is the best-behaved rendering on
        // OEM shades. A custom layout that cannot be built falls through.
        if (style == LayoutStyle.DECORATED) {
            val collapsed = remoteViews(context, payload, colours, image, expanded = false)
            val expanded = remoteViews(context, payload, colours, image, expanded = true)
            if (collapsed != null && expanded != null) {
                builder.setStyle(NotificationCompat.DecoratedCustomViewStyle())
                    .setCustomContentView(collapsed)
                    .setCustomBigContentView(expanded)
                    .setCustomHeadsUpContentView(collapsed)
            } else {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(payload.body ?: payload.title))
            }
        } else if (style == LayoutStyle.INBOX && payload.inboxLines.isNotEmpty()) {
            val inbox = NotificationCompat.InboxStyle().setBigContentTitle(payload.title)
            payload.inboxLines.forEach { inbox.addLine(it) }
            builder.setStyle(inbox)
        } else if (image != null && payload.image != null &&
            (style == LayoutStyle.BIG_PICTURE || style == LayoutStyle.AUTO)) {
            builder.setStyle(NotificationCompat.BigPictureStyle().bigPicture(image).setSummaryText(payload.body))
            builder.setLargeIcon(image)
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(payload.body ?: payload.title))
        }
        // The large icon is the campaign's mark when the image slot was not
        // used for a big picture: a fetched bitmap if one arrived, else the
        // bundled drawable. A vector is drawn into a bitmap because
        // Notification large icons are bitmaps.
        if (image == null || payload.image == null) {
            val large = image
                ?: bundledBitmap(context, payload.largeIcon)
                ?: bundledBitmap(context, payload.thumbnail)
            if (large != null) builder.setLargeIcon(large)
        }

        // Actions, primary first so the collapsed row (three slots on most
        // versions) shows the one the campaign is about.
        val ordered = payload.actions.sortedByDescending { if (it.primary) 1 else 0 }
        for (button in ordered) {
            val intent = CampaignActionReceiver.pendingIntent(context, payload, button)
            builder.addAction(iconRes(button.icon), button.label, intent)
        }

        val primary = ordered.firstOrNull()?.takeIf { it.action !is CampaignAction.Dismiss }
        builder.setContentIntent(
            primary?.let { CampaignActionReceiver.pendingIntent(context, payload, it) }
                ?: CampaignActionReceiver.openAppIntent(context, NotificationScreen.INBOX),
        )
        builder.setDeleteIntent(CampaignActionReceiver.dismissIntent(context, payload))
        return builder.build()
    }

    private fun remoteViews(
        context: Context,
        payload: CampaignPayload,
        colours: CampaignColours,
        image: Bitmap?,
        expanded: Boolean,
    ): RemoteViews? = runCatching {
        val layout = if (expanded) R.layout.notification_campaign_expanded else R.layout.notification_campaign_collapsed
        val views = RemoteViews(context.packageName, layout)
        views.setInt(R.id.campaign_root, "setBackgroundColor", colours.background)
        val gap = context.resources.displayMetrics.density *
            when (payload.layout.spacing) {
                LayoutSpacing.COMPACT -> 6f
                LayoutSpacing.COMFORTABLE -> 14f
                LayoutSpacing.NORMAL -> 10f
            }
        views.setViewPadding(R.id.campaign_root, (16 * context.resources.displayMetrics.density).toInt(),
            gap.toInt(), (16 * context.resources.displayMetrics.density).toInt(), gap.toInt())
        views.setImageViewResource(R.id.campaign_icon, iconRes((payload.icon as? CampaignAsset.Bundled)?.name))

        views.setTextViewText(R.id.campaign_title, styled(payload.title, payload.titleEmphasis))
        views.setInt(R.id.campaign_title, "setTextColor", colours.textPrimary)
        views.setTextViewTextSize(R.id.campaign_title, TypedValue.COMPLEX_UNIT_SP, titleSize(payload.titleSize))
        views.setInt(
            R.id.campaign_title, "setGravity",
            if (payload.layout.alignment == LayoutAlignment.CENTER) Gravity.CENTER_HORIZONTAL else Gravity.START,
        )

        views.setTextViewText(R.id.campaign_subtitle, payload.subtitle.orEmpty())
        views.setInt(R.id.campaign_subtitle, "setTextColor", colours.textSecondary)
        views.setViewVisibility(R.id.campaign_subtitle, if (payload.subtitle == null) android.view.View.GONE else android.view.View.VISIBLE)

        views.setTextViewText(R.id.campaign_body, styled(payload.body.orEmpty(), payload.bodyEmphasis))
        views.setInt(R.id.campaign_body, "setTextColor", colours.textPrimary)
        views.setInt(
            R.id.campaign_body, "setGravity",
            if (payload.layout.alignment == LayoutAlignment.CENTER) Gravity.CENTER_HORIZONTAL else Gravity.START,
        )
        views.setTextViewTextSize(R.id.campaign_body, TypedValue.COMPLEX_UNIT_SP, bodySize(payload.bodySize))
        views.setInt(R.id.campaign_body, "setMaxLines", if (expanded) payload.layout.expandedLines else payload.layout.collapsedLines)
        views.setViewVisibility(R.id.campaign_body, if (payload.body == null) android.view.View.GONE else android.view.View.VISIBLE)

        if (image != null) {
            views.setImageViewBitmap(R.id.campaign_image, image)
            views.setViewVisibility(R.id.campaign_image, android.view.View.VISIBLE)
        } else if (payload.thumbnail is CampaignAsset.Bundled) {
            views.setImageViewResource(R.id.campaign_image, iconRes(payload.thumbnail.name))
            views.setViewVisibility(R.id.campaign_image, android.view.View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.campaign_image, android.view.View.GONE)
        }
        // The line ids exist only in the expanded layout; writing them into the
        // collapsed one would be an action against a missing view.
        if (expanded) {
            for ((index, lineId) in INBOX_IDS.withIndex()) {
                val line = payload.inboxLines.getOrNull(index)
                views.setTextViewText(lineId, line.orEmpty())
                views.setInt(lineId, "setTextColor", colours.textSecondary)
                views.setViewVisibility(lineId, if (line != null) android.view.View.VISIBLE else android.view.View.GONE)
            }
        }
        views.setContentDescription(
            R.id.campaign_root,
            payload.contentDescription ?: payload.accessibilityLabel ?: payload.title,
        )
        views
    }.getOrNull()

    private val INBOX_IDS = intArrayOf(
        R.id.campaign_line_1, R.id.campaign_line_2, R.id.campaign_line_3, R.id.campaign_line_4,
    )

    private fun styled(text: String, emphasis: Emphasis): CharSequence {
        if (emphasis == Emphasis.NORMAL) return text
        val style = if (emphasis == Emphasis.BOLD) Typeface.BOLD else Typeface.ITALIC
        return SpannableString(text).apply { setSpan(StyleSpan(style), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }

    private fun titleSize(size: TextSize): Float = when (size) {
        TextSize.SMALL -> 15f
        TextSize.LARGE -> 19f
        else -> 17f
    }

    private fun bodySize(size: TextSize): Float = when (size) {
        TextSize.SMALL -> 12f
        TextSize.LARGE -> 16f
        else -> 14f
    }

    private fun priority(payload: CampaignPayload): Int = when {
        payload.isUrgent -> NotificationCompat.PRIORITY_HIGH
        payload.priority == "low" -> NotificationCompat.PRIORITY_LOW
        payload.priority == "min" -> NotificationCompat.PRIORITY_MIN
        else -> NotificationCompat.PRIORITY_DEFAULT
    }

    private fun category(payload: CampaignPayload): String = when (payload.category ?: payload.type) {
        "update", "app_update" -> NotificationCompat.CATEGORY_RECOMMENDATION
        "security_alert" -> NotificationCompat.CATEGORY_ERROR
        "maintenance" -> NotificationCompat.CATEGORY_STATUS
        "service_announcement" -> NotificationCompat.CATEGORY_SERVICE
        "product_announcement", "feature_intro", "rich_media" -> NotificationCompat.CATEGORY_PROMO
        "mail" -> NotificationCompat.CATEGORY_EMAIL
        else -> NotificationCompat.CATEGORY_EVENT
    }

    /** A drawable (vector included) drawn into a bitmap for the large-icon slot. */
    private fun bundledBitmap(context: Context, asset: CampaignAsset?): Bitmap? = runCatching {
        val name = (asset as? CampaignAsset.Bundled)?.name ?: return null
        val drawable = ContextCompat.getDrawable(context, largeIconRes(name)) ?: return null
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 48
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 48
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            drawable.setBounds(0, 0, width, height)
            drawable.draw(android.graphics.Canvas(bitmap))
        }
    }.getOrNull()

    /** The monochrome small/action icon: the platform tints it. */
    fun iconRes(name: String?): Int = when (name) {
        else -> R.drawable.ic_notification
    }

    /** The large-icon artwork, where colour is allowed. */
    private fun largeIconRes(name: String?): Int = when (name) {
        "play_store" -> R.drawable.ic_play_store
        "app" -> R.drawable.grapmail_logo
        else -> R.drawable.ic_notification
    }
}

/** Token → ARGB, from the real palette, then a contrast guard: a config can
 *  ask for a colour combination that is unreadable, and the text falls back
 *  rather than the notification becoming a blank rectangle. */
private class CampaignColours(private val dark: Boolean, payload: CampaignPayload) {
    private val p = GrapMailColors()

    private fun token(name: String?): Int? = when (name) {
        "brand", "accent", "primary" -> (if (dark) p.primarySolidDark else p.primarySolid).toArgb()
        "secondary" -> (if (dark) p.textSecondaryDark else p.textSecondary).toArgb()
        "muted" -> (if (dark) p.textTertiaryDark else p.textTertiary).toArgb()
        "on_accent" -> (if (dark) p.m3OnPrimaryDark else p.onPrimary).toArgb()
        "danger" -> (if (dark) p.swipeTrashDark else p.errorFill).toArgb()
        "success" -> (if (dark) p.successInkDark else p.successFill).toArgb()
        "warning" -> (if (dark) p.warnInkDark else p.warning).toArgb()
        "surface" -> (if (dark) p.cardDark else p.card).toArgb()
        "auto" -> null
        else -> null
    }

    private fun hex(name: String?): Int? = name
        ?.takeIf { it.matches(Regex("^#[0-9a-fA-F]{6}$")) }
        ?.let { 0xFF000000.toInt() or it.substring(1).toInt(16) }

    val accent: Int = token(payload.accentColor) ?: hex(payload.accentColor)
        ?: (if (dark) p.primarySolidDark else p.primarySolid).toArgb()

    val background: Int = hex(payload.backgroundColor) ?: token(payload.backgroundColor)
        ?: (if (dark) p.cardDark else p.card).toArgb()

    private val requestedText: Int = token(payload.textColor)
        ?: (if (dark) p.textPrimaryDark else p.textPrimary).toArgb()

    val textPrimary: Int = if (ColorUtils.calculateContrast(requestedText, background) >= 3.0) requestedText
        else (if (dark) p.textPrimaryDark else p.textPrimary).toArgb()

    val textSecondary: Int = if (ColorUtils.calculateContrast(
            (if (dark) p.textSecondaryDark else p.textSecondary).toArgb(), background,
        ) >= 3.0
    ) (if (dark) p.textSecondaryDark else p.textSecondary).toArgb()
    else textPrimary
}
