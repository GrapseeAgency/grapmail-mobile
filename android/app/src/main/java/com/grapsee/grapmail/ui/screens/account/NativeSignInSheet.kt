package com.grapsee.grapmail.ui.screens.account

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grapsee.grapmail.data.NativeOAuthApi
import com.grapsee.grapmail.data.NativeOAuthScopeDetail
import com.grapsee.grapmail.data.NativeOAuthSessionDto
import com.grapsee.grapmail.data.RememberedAccounts
import com.grapsee.grapmail.data.SessionRefresh
import com.grapsee.grapmail.data.SessionSnapshot
import com.grapsee.grapmail.data.SessionStore
import com.grapsee.grapmail.ui.components.GrapMailLogo
import com.grapsee.grapmail.ui.theme.LocalPalette
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val SIGNIN_SCOPES = setOf("openid", "profile", "email")

private fun safeHttpsUri(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (!trimmed.startsWith("https://")) return null
    return runCatching { Uri.parse(trimmed) }
        .getOrNull()
        ?.takeIf { it.scheme.equals("https", ignoreCase = true) && !it.host.isNullOrBlank() }
        ?.toString()
}

/**
 * Native "Sign in with Grapsee" overlay sheet (Google-style account picker + granular consent).
 *
 * Triggered by `grapmail://signin?session=<gns_...>` or
 * `https://grapsee.com/oauth/native/signin?session=<gns_...>`.
 *
 * Feature parity with the web SignInOverlayClient + ConsentPreviewCard:
 * - Lists all signed-in GrapMail accounts on this device (one-tap continue)
 * - Lists remembered signed-out accounts on this device (tap to sign back in & resume)
 * - Supports "Use another account" and "Create a GrapMail account" (auto-resumes on return)
 * - Granular per-scope checkboxes (Google Auth Platform trigger rule:
 *   sign-in + non-sign-in, or 2+ non-sign-in scopes)
 * - Verified badge plus Privacy Policy, Terms of Service, and Website links
 * - Redirects straight back to the calling app with the one-time PKCE code or access_denied
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NativeSignInSheet(
    sessionId: String,
    accountsVersion: Int,
    onUseAnotherAccount: () -> Unit,
    onCreateAccount: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var loading by remember(sessionId) { mutableStateOf(true) }
    var busy by remember(sessionId) { mutableStateOf(false) }
    var error by remember(sessionId) { mutableStateOf<String?>(null) }
    var session by remember(sessionId) { mutableStateOf<NativeOAuthSessionDto?>(null) }
    var accounts by remember { mutableStateOf<List<SessionSnapshot>>(emptyList()) }
    var rememberedSignedOut by remember { mutableStateOf<List<RememberedAccounts.Record>>(emptyList()) }
    var consentAccount by remember(sessionId) { mutableStateOf<SessionSnapshot?>(null) }
    var consentScopes by remember(sessionId) { mutableStateOf<List<NativeOAuthScopeDetail>>(emptyList()) }
    var selectedScopes by remember(sessionId) { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(sessionId, accountsVersion) {
        val appCtx = context.applicationContext
        val live = SessionStore.snapshotAll(appCtx)
        accounts = live
        val liveIds = live.map { RememberedAccounts.canonical(it.address) }.toSet()
        rememberedSignedOut = runCatching {
            RememberedAccounts.records(appCtx).first()
                .filter { RememberedAccounts.canonical(it.address) !in liveIds }
        }.getOrDefault(emptyList())
    }

    LaunchedEffect(sessionId) {
        loading = true
        error = null
        val res = NativeOAuthApi.getSession(sessionId)
        res.onSuccess { dto ->
            if (dto.status != "pending") {
                error = "This sign-in request has already been completed or expired."
            } else {
                session = dto
            }
        }.onFailure { err ->
            error = err.message ?: "Could not load sign-in session."
        }
        loading = false
    }

    fun openExternalUrl(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun openRedirectAndClose(redirectUrl: String?) {
        if (!redirectUrl.isNullOrBlank()) openExternalUrl(redirectUrl)
        onDismiss()
    }

    fun freshTokenFor(account: SessionSnapshot, onToken: (String?) -> Unit) {
        scope.launch {
            if (account.unexpired) {
                onToken(account.token)
                return@launch
            }
            val appCtx = context.applicationContext
            val switched = SessionStore.switchTo(appCtx, account.address)
            val refreshed = if (switched) SessionRefresh.refresh(appCtx) else false
            val updated = if (refreshed) SessionStore.snapshot(appCtx) else null
            onToken(updated?.token ?: account.token)
        }
    }

    fun submitApproval(account: SessionSnapshot, consent: Boolean, grantedScopes: List<String>? = null) {
        if (busy) return
        busy = true
        error = null
        freshTokenFor(account) { token ->
            if (token.isNullOrBlank()) {
                busy = false
                error = "Your session for ${account.address} expired. Please sign in again."
                return@freshTokenFor
            }
            scope.launch {
                NativeOAuthApi.approve(sessionId, token, consent, grantedScopes)
                    .onSuccess { reply ->
                        busy = false
                        if (reply.consentRequired) {
                            val details = reply.scopeDetails.ifEmpty {
                                session?.scopeDetails.orEmpty().ifEmpty {
                                    session?.scopes.orEmpty().map {
                                        NativeOAuthScopeDetail(name = it, description = it)
                                    }
                                }
                            }
                            consentAccount = account
                            consentScopes = details
                            selectedScopes = details.map { it.name }.toSet()
                        } else {
                            openRedirectAndClose(reply.redirect)
                        }
                    }
                    .onFailure { err ->
                        busy = false
                        error = err.message ?: "Could not complete sign-in."
                    }
            }
        }
    }

    fun cancelAndDeny() {
        if (busy) return
        busy = true
        scope.launch {
            val redirect = NativeOAuthApi.deny(sessionId).getOrNull()?.redirect
            busy = false
            openRedirectAndClose(redirect)
        }
    }

    ModalBottomSheet(
        onDismissRequest = { cancelAndDeny() },
        sheetState = sheetState,
        containerColor = palette.card,
        contentColor = palette.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GrapMailLogo(size = 34.dp)
            Spacer(Modifier.height(12.dp))

            val client = session?.client
            val clientName = client?.name?.ifBlank { "this app" } ?: "Grapsee"
            val verified = client?.verified == true
            val safePolicy = safeHttpsUri(client?.policyUri)
            val safeTos = safeHttpsUri(client?.tosUri)
            val safeWebsite = safeHttpsUri(client?.clientUri)

            if (consentAccount != null) {
                val list = consentScopes.ifEmpty {
                    session?.scopes.orEmpty().map { NativeOAuthScopeDetail(name = it, description = it) }
                }
                val signInCount = list.count { it.name in SIGNIN_SCOPES }
                val nonSignInCount = list.count { it.name !in SIGNIN_SCOPES }
                val granular = (signInCount >= 1 && nonSignInCount >= 1) || nonSignInCount >= 2

                Text(
                    text = "$clientName wants access to your Grapsee Account",
                    color = palette.textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = consentAccount!!.address,
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                )
                if (verified) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "✓ Verified Grapsee app",
                        color = palette.primarySolid,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Spacer(Modifier.height(16.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.bg)
                        .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (granular) "Select what $clientName can access:"
                        else "This will allow $clientName to:",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    list.forEach { item ->
                        val isSignIn = item.name in SIGNIN_SCOPES
                        val checked = isSignIn || item.name in selectedScopes
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = granular && !isSignIn && !busy) {
                                    selectedScopes = if (item.name in selectedScopes) {
                                        selectedScopes - item.name
                                    } else {
                                        selectedScopes + item.name
                                    }
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            if (granular) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = if (isSignIn || busy) null else { now ->
                                        selectedScopes = if (now) selectedScopes + item.name
                                        else selectedScopes - item.name
                                    },
                                    enabled = !isSignIn && !busy,
                                    colors = CheckboxDefaults.colors(checkedColor = palette.primarySolid),
                                    modifier = Modifier.size(22.dp),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 6.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(palette.primarySolid),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = item.description.ifBlank { item.name },
                                    color = palette.textPrimary,
                                    fontSize = 14.sp,
                                )
                                if (item.sensitivity == "sensitive" || item.sensitivity == "restricted") {
                                    Text(
                                        text = "Sensitive permission (${item.name})",
                                        color = palette.textSecondary,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }
                }

                if (safePolicy != null || safeTos != null || safeWebsite != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        safePolicy?.let { url ->
                            TextButton(onClick = { openExternalUrl(url) }) {
                                Text("Privacy Policy", fontSize = 12.sp, color = palette.primarySolid)
                            }
                        }
                        safeTos?.let { url ->
                            TextButton(onClick = { openExternalUrl(url) }) {
                                Text("Terms of Service", fontSize = 12.sp, color = palette.primarySolid)
                            }
                        }
                        safeWebsite?.let { url ->
                            TextButton(onClick = { openExternalUrl(url) }) {
                                Text("Website", fontSize = 12.sp, color = palette.primarySolid)
                            }
                        }
                    }
                }

                error?.let { msg ->
                    Spacer(Modifier.height(10.dp))
                    Text(text = msg, color = Color(0xFFDC2626), fontSize = 13.sp)
                }

                Spacer(Modifier.height(16.dp))
                val effectiveGranted = list.map { it.name }.filter { it in SIGNIN_SCOPES || it in selectedScopes }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = { cancelAndDeny() },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            submitApproval(
                                consentAccount!!,
                                consent = true,
                                grantedScopes = if (granular) effectiveGranted else null,
                            )
                        },
                        enabled = !busy && effectiveGranted.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primarySolid),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        } else {
                            Text("Continue", color = Color.White)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { consentAccount = null; error = null },
                    enabled = !busy,
                ) {
                    Text("Choose a different account", color = palette.primarySolid)
                }
            } else {
                Text(
                    text = "Sign in with Grapsee",
                    color = palette.textPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (session != null) "Choose an account to continue to $clientName"
                    else "Loading sign-in request…",
                    color = palette.textSecondary,
                    fontSize = 14.sp,
                )
                if (verified) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "✓ Verified app",
                        color = palette.primarySolid,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                Spacer(Modifier.height(16.dp))

                when {
                    loading -> {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(vertical = 24.dp),
                            color = palette.primarySolid,
                        )
                    }
                    session == null -> {
                        Text(
                            text = error ?: "This sign-in link is invalid or expired.",
                            color = Color(0xFFDC2626),
                            fontSize = 14.sp,
                        )
                        Spacer(Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Close")
                        }
                    }
                    else -> {
                        if (accounts.isNotEmpty() || rememberedSignedOut.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.bg)
                                    .border(1.dp, palette.border, RoundedCornerShape(14.dp)),
                            ) {
                                accounts.forEachIndexed { idx, acct ->
                                    if (idx > 0) HorizontalDivider(color = palette.border)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !busy) {
                                                submitApproval(acct, consent = false)
                                            }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        val initial = (acct.displayName.ifBlank { acct.address })
                                            .firstOrNull()?.uppercaseChar()?.toString() ?: "G"
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(palette.primarySolid),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = initial,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 16.sp,
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = acct.displayName.ifBlank { acct.address.substringBefore('@') },
                                                color = palette.textPrimary,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = acct.address,
                                                color = palette.textSecondary,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (busy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = palette.primarySolid,
                                            )
                                        }
                                    }
                                }
                                rememberedSignedOut.forEachIndexed { idx, rec ->
                                    if (accounts.isNotEmpty() || idx > 0) HorizontalDivider(color = palette.border)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !busy) { onUseAnotherAccount() }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        val label = rec.displayName.ifBlank { rec.address.substringBefore('@') }
                                        val initial = label.firstOrNull()?.uppercaseChar()?.toString() ?: "G"
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(palette.border),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = initial,
                                                color = palette.textPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 16.sp,
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = label,
                                                color = palette.textPrimary,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${rec.address} · Signed out",
                                                color = palette.textSecondary,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                        } else {
                            Text(
                                text = "No GrapMail account is signed in on this device yet.",
                                color = palette.textSecondary,
                                fontSize = 14.sp,
                            )
                            Spacer(Modifier.height(12.dp))
                        }

                        error?.let { msg ->
                            Text(text = msg, color = Color(0xFFDC2626), fontSize = 13.sp)
                            Spacer(Modifier.height(10.dp))
                        }

                        OutlinedButton(
                            onClick = onUseAnotherAccount,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(if (accounts.isEmpty() && rememberedSignedOut.isEmpty()) "Sign in to GrapMail" else "Use another account")
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onCreateAccount,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Create a GrapMail account")
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(
                            onClick = { cancelAndDeny() },
                            enabled = !busy,
                        ) {
                            Text("Cancel", color = palette.textSecondary)
                        }
                    }
                }
            }
        }
    }
}
