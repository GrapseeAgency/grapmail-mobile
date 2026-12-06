package com.grapsee.grapmail.ui.screens.mail

import com.grapsee.grapmail.ui.components.gmMaxWidth
import com.grapsee.grapmail.ui.components.GMLayout
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import com.grapsee.grapmail.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.grapsee.grapmail.data.Api
import com.grapsee.grapmail.data.MailStorageResponse
import com.grapsee.grapmail.data.SessionStore
import com.grapsee.grapmail.ui.theme.LocalPalette
import kotlinx.coroutines.launch

/**
 * The storage banner above the mail list, the way Gmail warns as an account fills.
 *
 * Read when the mailbox comes to the front (at most once a minute, the server
 * caches the sum for that long anyway). Drawn only at 80% and above; "Not now"
 * hides it until the level rises. A failed read draws nothing: no banner is a
 * smaller claim than a wrong one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StorageBanner(onOpenFiles: () -> Unit) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sessionIds = remember(context) { SessionStore.sessionIds(context) }
    val activeId by sessionIds.collectAsStateWithLifecycle(initialValue = null)
    val sessionId = activeId ?: return
    var usage by remember(sessionId) { mutableStateOf<MailStorageResponse?>(null) }
    var dismissedWarning by rememberSaveable(sessionId) { mutableStateOf<String?>(null) }
    var lastRead by remember(sessionId) { mutableStateOf(0L) }
    val owner = LocalLifecycleOwner.current

    fun read() {
        val now = System.currentTimeMillis()
        if (now - lastRead < 60_000) return
        lastRead = now
        scope.launch {
            val session = SessionStore.snapshotAll(context).firstOrNull()?.takeIf { it.id == sessionId } ?: return@launch
            val response = runCatching { Api.mailStorage(session.token) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                .getOrNull()?.takeIf { it.success }
            if (SessionStore.isCurrent(context, sessionId)) usage = response
        }
    }

    DisposableEffect(owner, sessionId) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) read() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    val u = usage ?: return
    val warningId = "$sessionId:${u.level}"
    if (u.level == "ok" || warningId == dismissedWarning) return
    val full = u.level == "full"
    val title = if (full) stringResource(R.string.mail_storage_full)
    else stringResource(R.string.mail_storage_almost_full)
    Column(
        // Capped and centred on wide windows, in line with the capped list.
        Modifier.gmMaxWidth(GMLayout.Readable).padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (u.level == "warning") palette.warnChipBg else palette.error.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("mail-storage-banner"),
    ) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = if (u.level == "warning") palette.warnInk else palette.error)
        Text(stringResource(R.string.mail_storage_body, u.usedLabel, u.limitLabel, formatPercent(u.percent)),
            fontSize = 12.sp, color = palette.textSecondary)
        // Wraps at large text instead of pushing "Not now" off the banner.
        FlowRow {
            TextButton(onClick = onOpenFiles) { Text(stringResource(R.string.mail_storage_see_files)) }
            TextButton(onClick = { dismissedWarning = warningId }) { Text(stringResource(R.string.mail_common_not_now)) }
        }
    }
}

private fun formatPercent(p: Double): String =
    if (p % 1.0 == 0.0) "${p.toInt()}%" else "%.1f%%".format(p)
