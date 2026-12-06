package com.grapsee.grapmail.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.grapsee.grapmail.data.SessionStore
import kotlinx.coroutines.flow.first

/**
 * What the home-screen widget is allowed to say.
 *
 * The last unread count a real read found — the background poll, or the stats
 * follow-up a push lands on — plus the newest sender line and the three most
 * recent messages (sender + subject) from that same read. The widget never
 * fetches on its own; when it has nothing, it says that instead of drawing a
 * zero it did not witness. A signed-out device shows silence, because silence
 * is not "0 unread".
 */
object MailWidgetState {
    private const val PREFS = "grapmail-widget"
    private const val KEY_SESSION = "session"
    private const val KEY_UNREAD = "unread"
    private const val KEY_LATEST = "latest"
    private const val KEY_RECENT = "recent"
    private const val RECENT_SEP = "\u0001"
    private const val FIELD_SEP = "\u0002"
    private const val RECENT_LIMIT = 3

    data class Snapshot(
        val unread: Int?,
        val latest: String?,
        val recent: List<Pair<String, String>>,
    )

    suspend fun load(context: Context): Snapshot {
        val sessionId = SessionStore.sessionIds(context).first() ?: return Snapshot(null, null, emptyList())
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_SESSION, null) != sessionId) return Snapshot(null, null, emptyList())
        return Snapshot(
            unread = prefs.getInt(KEY_UNREAD, -1).takeIf { it >= 0 },
            latest = prefs.getString(KEY_LATEST, null),
            recent = decode(prefs.getString(KEY_RECENT, null)),
        )
    }

    /**
     * Record one real read's answer. A count-only read keeps the most recent
     * observed sender and rows for the same account.
     */
    suspend fun publish(
        context: Context,
        sessionId: String,
        unread: Int?,
        latest: String?,
        recent: List<Pair<String, String>>? = null,
    ) {
        if (!SessionStore.isCurrent(context, sessionId)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sameSession = prefs.getString(KEY_SESSION, null) == sessionId
        val nextUnread = unread ?: -1
        val nextLatest = latest?.take(120)
            ?: prefs.getString(KEY_LATEST, null).takeIf { sameSession && recent == null }
        val nextRecent = recent?.let(::encode)
            ?: prefs.getString(KEY_RECENT, null).takeIf { sameSession }
        if (sameSession && nextUnread == prefs.getInt(KEY_UNREAD, -1) &&
            nextLatest == prefs.getString(KEY_LATEST, null) && nextRecent == prefs.getString(KEY_RECENT, null)
        ) return

        prefs.edit()
            .putString(KEY_SESSION, sessionId)
            .putInt(KEY_UNREAD, nextUnread)
            .putString(KEY_LATEST, nextLatest)
            .putString(KEY_RECENT, nextRecent)
            .apply()
        refresh(context)
    }

    suspend fun refresh(context: Context) {
        runCatching { UnreadWidget().updateAll(context) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }

    /** A sign-out takes its count with it. */
    suspend fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        refresh(context)
    }

    private fun encode(recent: List<Pair<String, String>>): String =
        recent.take(RECENT_LIMIT).joinToString(RECENT_SEP) { pair ->
            pair.first.take(48).replace(RECENT_SEP, " ").replace(FIELD_SEP, " ") +
                FIELD_SEP +
                pair.second.take(80).replace(RECENT_SEP, " ").replace(FIELD_SEP, " ")
        }

    private fun decode(raw: String?): List<Pair<String, String>> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(RECENT_SEP).mapNotNull { chunk ->
            val parts = chunk.split(FIELD_SEP)
            if (parts.size >= 2) parts[0] to parts[1] else null
        }
    }
}
