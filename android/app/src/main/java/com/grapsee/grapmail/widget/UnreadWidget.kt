package com.grapsee.grapmail.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.grapsee.grapmail.MainActivity
import com.grapsee.grapmail.R

/**
 * The home-screen widget — unread count, the newest three messages (sender and
 * subject) from the last real read, tapping anywhere opens GrapMail, and the
 * bottom row starts a new message (roadmap F02: unread badge, latest three,
 * compose shortcut). The widget itself never asks the server; what it draws can
 * never be fresher than a real read (see [MailWidgetState]).
 */
class UnreadWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = MailWidgetState.load(context)
        provideContent { UnreadContent(snapshot) }
    }
}

/** The receiver the launcher talks to. */
class UnreadWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = UnreadWidget()
}

/** The compose shortcut row — opens GrapMail on the compose surface. */
class StartComposeCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        context.startActivity(
            Intent(context, MainActivity::class.java).apply {
                action = MainActivity.COMPOSE_ACTION
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
        )
    }
}

// Brand tokens as the widget draws them — the same measured values the app's
// palettes carry, in their light and dark pairs.
//
// Glance 1.1.1 has exactly one factory, ColorProvider(color). There is no
// ColorProvider(day = …, night = …) overload (that is what the first attempt
// called), and androidx.glance.color.ColorProviders is a Material colour
// scheme, not a light/dark pair (that is what the second attempt imported).
// So the pair is resolved here from the launcher's current uiMode and each
// token becomes a single-colour provider.
private class WidgetPalette(context: Context) {
    private val night = (context.resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun of(light: Color, dark: Color): ColorProvider =
        ColorProvider(if (night) dark else light)

    val canvas = of(Color(0xFFFBFCFE), Color(0xFF0A0A0C))
    val ink = of(Color(0xFF0F172A), Color(0xFFEAEAEA))
    val sub = of(Color(0xFF5B6B84), Color(0xFF9E9EA5))
    val accent = of(Color(0xFF1A6DF0), Color(0xFF8AB4F8))
}

@Composable
private fun UnreadContent(snapshot: MailWidgetState.Snapshot) {
    val context = LocalContext.current
    val palette = WidgetPalette(context)
    val canvas = palette.canvas
    val ink = palette.ink
    val sub = palette.sub
    val accent = palette.accent
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(canvas)
            .clickable(actionStartActivity<MainActivity>())
            .padding(14.dp),
    ) {
        Row(GlanceModifier.fillMaxWidth()) {
            Text(
                "GrapMail",
                style = TextStyle(color = sub, fontSize = 11.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(GlanceModifier.fillMaxWidth())
            Text(
                snapshot.unread?.toString() ?: "—",
                style = TextStyle(color = accent, fontSize = 20.sp, fontWeight = FontWeight.Bold),
            )
        }
        Spacer(GlanceModifier.height(6.dp))
        Text(
            when (snapshot.unread) {
                null -> context.getString(R.string.mail_widget_not_read_yet)
                0 -> context.getString(R.string.mail_widget_no_unread)
                else -> (snapshot.unread ?: 0).let { n ->
                    context.resources.getQuantityString(R.plurals.mail_widget_unread_count, n, n)
                }
            },
            style = TextStyle(color = ink, fontSize = 12.sp),
        )
        Spacer(GlanceModifier.height(6.dp))
        if (snapshot.recent.isEmpty()) {
            Text(
                snapshot.latest ?: context.getString(R.string.mail_widget_open_to_check),
                style = TextStyle(color = sub, fontSize = 11.sp),
                maxLines = 2,
            )
        } else {
            snapshot.recent.forEach { pair ->
                Text(
                    context.getString(R.string.mail_widget_recent_row, pair.first, pair.second),
                    style = TextStyle(color = ink, fontSize = 11.sp),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.height(3.dp))
            }
        }
        Spacer(GlanceModifier.height(6.dp))
        Text(
            context.getString(R.string.mail_widget_new_message),
            style = TextStyle(color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(actionRunCallback<StartComposeCallback>())
                .padding(top = 4.dp, bottom = 2.dp),
        )
    }
}
