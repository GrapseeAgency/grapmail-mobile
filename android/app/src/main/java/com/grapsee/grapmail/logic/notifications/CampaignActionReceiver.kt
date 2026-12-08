package com.grapsee.grapmail.logic.notifications

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.grapsee.grapmail.MainActivity
import com.grapsee.grapmail.data.Api
import com.grapsee.grapmail.data.SessionStore
import com.grapsee.grapmail.logic.PushSync
import kotlinx.coroutines.launch

/**
 * The only code that turns a campaign button into an Intent.
 *
 * Every PendingIntent is explicit (this receiver, or MainActivity) and every
 * destination is rebuilt here from validated values - the payload never carries
 * an Intent, a class name, an action string or a scheme. The receiver is not
 * exported, so only PendingIntents this app created can reach it; the checks
 * below are still repeated because a value that crossed a process boundary is
 * input, not trust.
 *
 * Mailbox operations reuse [com.grapsee.grapmail.logic.MailNotificationActionReceiver]
 * by sending it the same explicit broadcast the mail notification uses. One
 * path, one session check, one set of API calls - a second implementation of
 * "archive this message" would be a second place to get it wrong.
 */
class CampaignActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val app = context.applicationContext
        val campaignId = intent.getStringExtra(EXTRA_CAMPAIGN_ID)?.takeIf { SAFE_ID.matches(it) } ?: return
        val tag = intent.getStringExtra(EXTRA_TAG)?.takeIf { SAFE_ID.matches(it) } ?: campaignId
        when (intent.getStringExtra(EXTRA_KIND)) {
            "open_url" -> {
                val url = intent.getStringExtra(EXTRA_URL)
                if (url != null && NotificationDestinations.isApprovedAction(url)) {
                    open(app, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    receipt(app, campaignId, "opened")
                }
            }
            "open_play_store" -> {
                val pkg = intent.getStringExtra(EXTRA_PACKAGE)?.takeIf { PLAY_PACKAGE.matches(it) }
                    ?: app.packageName
                // The https listing, exactly the destination the campaign
                // documents. Play's App Links hand it to the Play Store app;
                // the browser shows the same page where they do not.
                open(app, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")))
                receipt(app, campaignId, "opened")
            }
            "open_screen" -> {
                val screen = intent.getStringExtra(EXTRA_SCREEN)?.let(NotificationScreen::fromWire) ?: NotificationScreen.INBOX
                open(app, screenIntent(app, screen))
                receipt(app, campaignId, "opened")
            }
            // The two actions that need the stored bearer: SessionStore's
            // snapshot is a suspend read, so the receiver keeps itself alive
            // with goAsync while it resolves one.
            "open_mail", "mail_action" -> {
                val kind = intent.getStringExtra(EXTRA_KIND)
                val id = intent.getStringExtra(EXTRA_MESSAGE_ID)?.takeIf { MAIL_ID.matches(it) }
                val operation = intent.getStringExtra(EXTRA_OPERATION)
                val pending = goAsync()
                PushSync.scope.launch {
                    try {
                        val session = SessionStore.snapshot(app)
                        if (kind == "open_mail") {
                            if (id != null && session != null) open(app, mailIntent(app, id, session.id))
                            else open(app, screenIntent(app, NotificationScreen.INBOX))
                        } else if (id != null && operation != null && operation in setOf("archive", "read") && session != null) {
                            // Exactly the mail notification's own explicit intent.
                            app.sendBroadcast(Intent(app, com.grapsee.grapmail.logic.MailNotificationActionReceiver::class.java).apply {
                                action = com.grapsee.grapmail.logic.Notifications.OPEN_MAIL
                                data = Uri.Builder().scheme("grapmail").authority("notification")
                                    .appendPath(id).appendPath(operation).build()
                                putExtra("messageId", id)
                                putExtra("sessionId", session.id)
                                putExtra("mailAction", operation)
                            })
                            NotificationManagerCompat.from(app).cancel(tag, NOTIFICATION_ID)
                        } else {
                            open(app, screenIntent(app, NotificationScreen.INBOX))
                        }
                        if (session != null) {
                            runCatching { Api.notificationReceipt(session.token, campaignId, "opened") }
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
            "acknowledge" -> {
                NotificationManagerCompat.from(app).cancel(tag, NOTIFICATION_ID)
                val eventId = intent.getStringExtra(EXTRA_EVENT_ID)?.takeIf { SAFE_ID.matches(it) }
                if (eventId != null) {
                    // The same endpoint the security hub and the security
                    // notification's "This was me" use; the receipt follows it.
                    PushSync.scope.launch {
                        val session = SessionStore.snapshot(app) ?: return@launch
                        runCatching { Api.acknowledgeSecurityEvent(session.token, eventId) }
                        runCatching { Api.notificationReceipt(session.token, campaignId, "acknowledged") }
                    }
                } else {
                    receipt(app, campaignId, "acknowledged")
                }
            }
            "dismiss" -> {
                NotificationManagerCompat.from(app).cancel(tag, NOTIFICATION_ID)
                receipt(app, campaignId, "dismissed")
            }
        }
    }

    private fun open(context: Context, intent: Intent): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (error: Exception) {
            Log.w(TAG, "could not open destination: ${error.javaClass.simpleName}")
            false
        }
    }

    private fun receipt(context: Context, campaignId: String, event: String) {
        PushSync.scope.launch {
            val session = SessionStore.snapshot(context) ?: return@launch
            runCatching { Api.notificationReceipt(session.token, campaignId, event) }
        }
    }

    companion object {
        private const val TAG = "GrapMailCampaign"
        const val ACTION = "com.grapsee.grapmail.CAMPAIGN_ACTION"
        private const val EXTRA_CAMPAIGN_ID = "grapmail.campaign"
        private const val EXTRA_KIND = "grapmail.kind"
        private const val EXTRA_URL = "grapmail.url"
        private const val EXTRA_PACKAGE = "grapmail.package"
        private const val EXTRA_SCREEN = "grapmail.screen"
        private const val EXTRA_MESSAGE_ID = "grapmail.messageId"
        private const val EXTRA_OPERATION = "grapmail.operation"
        private const val EXTRA_EVENT_ID = "grapmail.eventId"
        private const val EXTRA_TAG = "grapmail.tag"
        private const val NOTIFICATION_ID = 4400
        private val SAFE_ID = Regex("^[A-Za-z0-9_.:-]{1,64}$")
        private val MAIL_ID = Regex("^[0-9a-fA-F-]{8,64}$")
        private val PLAY_PACKAGE = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

        fun pendingIntent(context: Context, payload: CampaignPayload, button: CampaignButton): PendingIntent {
            val action = button.action
            val intent = Intent(context, CampaignActionReceiver::class.java).apply {
                this.action = ACTION
                data = Uri.Builder().scheme("grapmail").authority("campaign")
                    .appendPath(payload.id).appendPath(button.id).build()
                putExtra(EXTRA_CAMPAIGN_ID, payload.id)
                putExtra(EXTRA_TAG, payload.notificationTag)
                when (action) {
                    is CampaignAction.OpenUrl -> { putExtra(EXTRA_KIND, "open_url"); putExtra(EXTRA_URL, action.url) }
                    is CampaignAction.OpenPlayStore -> { putExtra(EXTRA_KIND, "open_play_store"); putExtra(EXTRA_PACKAGE, action.packageName) }
                    is CampaignAction.OpenScreen -> { putExtra(EXTRA_KIND, "open_screen"); putExtra(EXTRA_SCREEN, action.screen.wire) }
                    is CampaignAction.OpenMail -> { putExtra(EXTRA_KIND, "open_mail"); putExtra(EXTRA_MESSAGE_ID, action.messageId) }
                    is CampaignAction.MailboxAction -> {
                        putExtra(EXTRA_KIND, "mail_action")
                        putExtra(EXTRA_MESSAGE_ID, action.messageId)
                        putExtra(EXTRA_OPERATION, action.operation.wire)
                    }
                    is CampaignAction.Acknowledge -> {
                        putExtra(EXTRA_KIND, "acknowledge")
                        putExtra(EXTRA_EVENT_ID, action.eventId)
                    }
                    CampaignAction.Dismiss -> putExtra(EXTRA_KIND, "dismiss")
                }
            }
            return PendingIntent.getBroadcast(
                context, (payload.id + "|" + button.id).hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        fun dismissIntent(context: Context, payload: CampaignPayload): PendingIntent =
            PendingIntent.getBroadcast(
                context, (payload.id + "|swipe").hashCode(),
                Intent(context, CampaignActionReceiver::class.java).apply {
                    action = ACTION
                    data = Uri.Builder().scheme("grapmail").authority("campaign")
                        .appendPath(payload.id).appendPath("swipe").build()
                    putExtra(EXTRA_CAMPAIGN_ID, payload.id)
                    putExtra(EXTRA_TAG, payload.notificationTag)
                    putExtra(EXTRA_KIND, "dismiss")
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        fun openAppIntent(context: Context, screen: NotificationScreen): PendingIntent =
            PendingIntent.getActivity(
                context, ("open|" + screen.wire).hashCode(), screenIntent(context, screen),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        private fun screenIntent(context: Context, screen: NotificationScreen) =
            Intent(context, MainActivity::class.java).apply {
                action = MainActivity.OPEN_SCREEN
                putExtra(MainActivity.EXTRA_SCREEN, screen.wire)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }

        private fun mailIntent(context: Context, messageId: String, sessionId: String) =
            Intent(context, MainActivity::class.java).apply {
                action = com.grapsee.grapmail.logic.Notifications.OPEN_MAIL
                data = Uri.Builder().scheme("grapmail").authority("notification")
                    .appendPath(messageId).appendPath("open").build()
                putExtra("messageId", messageId)
                putExtra("sessionId", sessionId)
                putExtra("mailAction", "open")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
    }
}

private val MailboxOperation.wire: String
    get() = when (this) {
        MailboxOperation.ARCHIVE -> "archive"
        MailboxOperation.READ -> "read"
    }
