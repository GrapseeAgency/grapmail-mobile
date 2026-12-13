package com.grapsee.grapmail.ui.screens.security

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grapsee.grapmail.R
import com.grapsee.grapmail.data.Api
import com.grapsee.grapmail.data.ApiException
import com.grapsee.grapmail.data.AppPasswordDto
import com.grapsee.grapmail.data.SessionStore
import com.grapsee.grapmail.logic.AppPasswordsEvent
import com.grapsee.grapmail.logic.AppPasswordsState
import com.grapsee.grapmail.logic.reduceAppPasswords
import com.grapsee.grapmail.ui.components.AccountLink
import com.grapsee.grapmail.ui.components.AccountScreen
import com.grapsee.grapmail.ui.components.AppTextField
import com.grapsee.grapmail.ui.components.GMAutofill
import com.grapsee.grapmail.ui.components.GradientButton
import com.grapsee.grapmail.ui.components.GrapGlyph
import com.grapsee.grapmail.ui.components.InfoCard
import com.grapsee.grapmail.ui.components.ListSkeleton
import com.grapsee.grapmail.ui.components.OfflineBanner
import com.grapsee.grapmail.ui.theme.LocalPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * App passwords: the per-client credentials a mail client uses when the
 * account has a second factor (backend: auth-app-passwords.ts).
 *
 * The screen owns three jobs the web security page also has: list the active
 * rows (label, prefix, last used, created), mint one after proving the account
 * password, and revoke one. The create response carries the plaintext exactly
 * once, so it is shown in a dedicated card with a copy action and an explicit
 * warning; it lives in [AppPasswordsState] and nowhere else (no prefs, no
 * saved-state bundle, no log), and leaving with it on screen asks first.
 *
 * Direction-agnostic layout (start/end spacing, weighted rows) so the Arabic,
 * Urdu and Hebrew builds mirror it without a second arrangement.
 */
@Composable
fun AppPasswordsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current
    val clipboard = LocalClipboardManager.current

    var state by remember { mutableStateOf(AppPasswordsState()) }
    var copied by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }

    fun send(event: AppPasswordsEvent) {
        state = reduceAppPasswords(state, event)
    }

    /** The one error sentence: the server's when it sent one, else the app's. */
    fun problemText(e: Throwable): String = when (e) {
        is ApiException -> e.message ?: context.getString(R.string.acct_network_error)
        else -> context.getString(R.string.acct_network_error)
    }

    suspend fun load() {
        send(AppPasswordsEvent.LoadStarted)
        try {
            val token = SessionStore.token(context)
                ?: throw IllegalStateException(context.getString(R.string.acct_sign_in_again))
            val resp = Api.listAppPasswords(token)
            send(AppPasswordsEvent.Loaded(resp.appPasswords))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            send(AppPasswordsEvent.LoadFailed(problemText(e)))
        }
    }

    LaunchedEffect(Unit) { load() }

    fun create() {
        val current = state
        if (!current.canCreate) return
        send(AppPasswordsEvent.CreateStarted)
        scope.launch {
            try {
                val token = SessionStore.token(context)
                    ?: throw IllegalStateException(context.getString(R.string.acct_sign_in_again))
                val resp = Api.createAppPassword(token, current.label.trim(), current.password)
                val item = resp.appPassword
                val secret = resp.secret
                if (!resp.success || item == null || secret.isNullOrBlank()) {
                    send(AppPasswordsEvent.CreateFailed(resp.error ?: context.getString(R.string.acct_app_passwords_create_failed)))
                } else {
                    copied = false
                    send(AppPasswordsEvent.Created(item, secret, context.getString(R.string.acct_app_passwords_created_note)))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                send(AppPasswordsEvent.CreateFailed(problemText(e)))
            }
        }
    }

    fun revoke(item: AppPasswordDto) {
        send(AppPasswordsEvent.RevokeStarted(item.id))
        scope.launch {
            try {
                val token = SessionStore.token(context)
                    ?: throw IllegalStateException(context.getString(R.string.acct_sign_in_again))
                val resp = Api.revokeAppPassword(token, item.id)
                if (!resp.success) {
                    send(AppPasswordsEvent.RevokeFailed(resp.error ?: context.getString(R.string.acct_app_passwords_revoke_failed)))
                } else {
                    send(AppPasswordsEvent.Revoked(item.id, context.getString(R.string.acct_app_passwords_revoked_note)))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                send(AppPasswordsEvent.RevokeFailed(problemText(e)))
            }
        }
    }

    // The secret is shown once: the system back gesture must not silently
    // throw away the only copy (the header arrow goes through the same guard).
    BackHandler(enabled = state.secret != null) { leaving = true }

    AccountScreen(
        onBack = { if (state.secret != null) leaving = true else onBack() },
        illustration = "ill_sec_app_passwords",
        illustrationWidth = 150,
        title = stringResource(R.string.acct_app_passwords_title),
        body = stringResource(R.string.acct_app_passwords_body),
        footer = {
            Column {
                if (state.secret != null) {
                    GradientButton(
                        stringResource(R.string.acct_app_passwords_saved),
                        onClick = { send(AppPasswordsEvent.SecretDismissed) },
                        trailing = { Icon(GrapGlyph.Check.vector, contentDescription = null, modifier = Modifier.padding(start = 6.dp)) },
                    )
                } else {
                    GradientButton(
                        if (state.creating) stringResource(R.string.acct_app_passwords_creating)
                        else stringResource(R.string.acct_app_passwords_create),
                        onClick = { create() },
                        enabled = state.canCreate,
                        busy = state.creating,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    AccountLink(
                        stringResource(R.string.acct_app_passwords_back),
                        { if (state.secret != null) leaving = true else onBack() },
                    )
                }
            }
        },
    ) {
        OfflineBanner()

        // The one-time secret, above everything: copying it is the only way
        // to keep the credential, and nothing else on this screen matters
        // until it is saved.
        state.secret?.let { secret ->
            InfoCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(GrapGlyph.Key.vector, contentDescription = null, tint = palette.primarySolid, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.acct_app_passwords_secret_title),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.acct_app_passwords_secret_warning),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = palette.warnInk,
                )
                Spacer(Modifier.height(10.dp))
                // Selectable as well as copyable: a clipboard that refuses
                // (or a person who prefers to read it into another device)
                // still has the full text on screen.
                SelectionContainer {
                    Text(
                        secret,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.softFill)
                            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            clipboard.setText(AnnotatedString(secret))
                            copied = true
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        if (copied) GrapGlyph.CheckCircle.vector else GrapGlyph.Copy.vector,
                        contentDescription = null,
                        tint = palette.primarySolid,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        if (copied) stringResource(R.string.acct_app_passwords_copied)
                        else stringResource(R.string.acct_app_passwords_copy),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primarySolid,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        // The create form, hidden while the secret is on screen: the account
        // password has already been spent and the next action is "copy".
        if (state.secret == null) {
            InfoCard {
                Text(
                    stringResource(R.string.acct_app_passwords_create_title),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                Spacer(Modifier.height(10.dp))
                AppTextField(
                    label = stringResource(R.string.acct_app_passwords_label),
                    value = state.label,
                    onValueChange = { send(AppPasswordsEvent.LabelChanged(it)) },
                    hint = stringResource(R.string.acct_app_passwords_label_hint),
                )
                Spacer(Modifier.height(12.dp))
                AppTextField(
                    label = stringResource(R.string.acct_app_passwords_password),
                    value = state.password,
                    onValueChange = { send(AppPasswordsEvent.PasswordChanged(it)) },
                    password = true,
                    hint = stringResource(R.string.acct_app_passwords_password_hint),
                    autofill = GMAutofill.Password,
                )
            }
            Spacer(Modifier.height(14.dp))
        }

        // The list.
        when {
            state.items == null && state.loading ->
                ListSkeleton(rows = 2, avatar = false, label = stringResource(R.string.acct_loading))

            state.items == null && state.failed ->
                Column {
                    Text(
                        stringResource(R.string.acct_app_passwords_load_failed),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = palette.textSecondary,
                    )
                    Spacer(Modifier.height(4.dp))
                    AccountLink(stringResource(R.string.states_retry), { scope.launch { load() } })
                }

            state.items.isNullOrEmpty() ->
                Text(
                    stringResource(R.string.acct_app_passwords_empty),
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )

            else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.items.orEmpty().forEach { item ->
                    AppPasswordCard(
                        item = item,
                        busy = state.busyId == item.id,
                        onRevoke = { send(AppPasswordsEvent.RevokeRequested(item)) },
                    )
                }
            }
        }

        if (state.notice != null) {
            Spacer(Modifier.height(8.dp))
            Text(state.notice ?: "", fontSize = 12.sp, color = palette.success)
        }
        if (state.error != null) {
            Spacer(Modifier.height(8.dp))
            Text(state.error ?: "", fontSize = 12.sp, color = palette.error)
        }

        Spacer(Modifier.height(12.dp))
        InfoNoteCard(
            title = stringResource(R.string.acct_app_passwords_note_title),
            body = stringResource(R.string.acct_app_passwords_note_body),
        )
    }

    state.revokeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { if (state.busyId == null) send(AppPasswordsEvent.RevokeCancelled) },
            title = { Text(stringResource(R.string.acct_app_passwords_revoke_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.acct_app_passwords_revoke_body,
                        target.label.ifBlank { target.prefix },
                    ),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = state.busyId == null,
                    onClick = { revoke(target) },
                ) { Text(stringResource(R.string.acct_app_passwords_revoke_confirm), color = palette.error) }
            },
            dismissButton = {
                TextButton(
                    enabled = state.busyId == null,
                    onClick = { send(AppPasswordsEvent.RevokeCancelled) },
                ) { Text(stringResource(R.string.acct_app_passwords_keep)) }
            },
        )
    }

    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(R.string.acct_app_passwords_discard_title)) },
            text = { Text(stringResource(R.string.acct_app_passwords_discard_body)) },
            confirmButton = {
                TextButton(onClick = { leaving = false; onBack() }) {
                    Text(stringResource(R.string.acct_app_passwords_leave))
                }
            },
            dismissButton = {
                TextButton(onClick = { leaving = false }) {
                    Text(stringResource(R.string.acct_app_passwords_stay))
                }
            },
        )
    }
}

/** One active app password: label, masked prefix, when it was used and made. */
@Composable
private fun AppPasswordCard(
    item: AppPasswordDto,
    busy: Boolean,
    onRevoke: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .background(palette.card)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                item.label.ifBlank { item.prefix },
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Only the stored prefix is ever known here: the secret itself is
            // not kept anywhere after its one showing.
            Text(
                "${item.prefix}…",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = palette.textTertiary,
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            listOfNotNull(
                item.lastUsedAt?.takeIf(String::isNotBlank)
                    ?.let { stringResource(R.string.acct_app_passwords_last_used, relativeTime(it)) }
                    ?: stringResource(R.string.acct_app_passwords_never_used),
                item.createdAt?.takeIf(String::isNotBlank)
                    ?.let { stringResource(R.string.acct_app_passwords_created, absoluteDateTime(it)) },
                item.expiresAt?.takeIf(String::isNotBlank)
                    ?.let { stringResource(R.string.acct_app_passwords_expires, absoluteDateTime(it)) },
            ).joinToString(" · "),
            fontSize = 11.sp,
            color = palette.textTertiary,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = !busy, onClick = onRevoke)
                .padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (busy) stringResource(R.string.acct_app_passwords_revoking)
                else stringResource(R.string.acct_app_passwords_revoke),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (busy) palette.textTertiary else palette.error,
            )
        }
    }
}
