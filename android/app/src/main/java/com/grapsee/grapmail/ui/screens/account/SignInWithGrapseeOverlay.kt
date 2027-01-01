package com.grapsee.grapmail.ui.screens.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grapsee.grapmail.data.SessionSnapshot
import com.grapsee.grapmail.logic.NativeSignInRequest
import com.grapsee.grapmail.logic.SignInWithGrapsee
import com.grapsee.grapmail.ui.components.GrapMailLogo
import com.grapsee.grapmail.ui.theme.AvatarInk
import com.grapsee.grapmail.ui.theme.LocalPalette
import com.grapsee.grapmail.ui.theme.avatarColor
import com.grapsee.grapmail.ui.theme.avatarFill
import kotlinx.coroutines.launch

/**
 * Sign in with Grapsee overlay, rendered as a bottom sheet inside the host
 * app's window. The overlay never navigates to a separate page. Sequence:
 *   1. Load the native session (requesting app's name, verified badge,
 *      scopes, redirect host).
 *   2. User picks an account from the signed-in GrapMail accounts.
 *   3. If consent is needed, show the scope list and an Allow button.
 *   4. Approve → deep link carries a one-time code back to the requester.
 *   5. Cancel → deny the session and redirect with an error.
 * Tokens never travel on the deep link URL.
 */
@Composable
fun SignInWithGrapseeOverlay(
    sessionId: String,
    onClose: () -> Unit,
    onNeedSignIn: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var request by remember { mutableStateOf<NativeSignInRequest?>(null) }
    var accounts by remember { mutableStateOf<List<SessionSnapshot>>(emptyList()) }
    var consent by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<SessionSnapshot?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(sessionId) {
        loaded = false
        runCatching {
            request = SignInWithGrapsee.load(sessionId)
            accounts = SignInWithGrapsee.accounts(context)
        }.onFailure { error = it.message }
        loaded = true
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(palette.scrim)
            .padding(20.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(palette.card)
                .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                .padding(22.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header with Grapsee branding and close affordance
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                GrapMailLogo(size = 22.dp)
                Text(
                    "Sign in with Grapsee",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = {
                        if (!busy) {
                            scope.launch {
                                runCatching { SignInWithGrapsee.deny(sessionId) }
                                    .onSuccess {
                                        SignInWithGrapsee.openRedirect(context, it)
                                        onClose()
                                    }
                                    .onFailure { error = it.message }
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(palette.softFill)
                        .semantics { contentDescription = "Cancel sign-in request" },
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            HorizontalDivider(color = palette.border)

            // App identity header: verified badge, request title, redirect host
            if (request == null) {
                Text(
                    "Checking sign-in request…",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
            } else {
                val r = request!!
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (r.clientVerified) {
                        Text(
                            "✓ Verified app",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.successInk,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.successChipBg)
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                    Text(
                        if (consent) "Allow ${r.clientName} to access your Grapsee account"
                        else "Choose an account",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                    Text(
                        if (r.redirectHost.isNotBlank()) "to continue to ${r.clientName} (${r.redirectHost})"
                        else "to continue to ${r.clientName}",
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                    )
                }
            }

            error?.let {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.errorContainer)
                        .padding(13.dp),
                ) {
                    Text("!", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onErrorContainer)
                    Text(it, fontSize = 13.sp, color = palette.onErrorContainer)
                }
            }

            // No accounts: prompt to sign in to GrapMail first
            if (loaded && accounts.isEmpty() && error == null) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Sign in to GrapMail first, then return to this request.",
                        fontSize = 14.sp,
                        color = palette.textSecondary,
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primarySolid,
                            contentColor = palette.onPrimary,
                        ),
                        onClick = onNeedSignIn,
                    ) {
                        Text("Sign in to GrapMail")
                    }
                }
            }

            if (!consent) {
                accounts.forEach { account ->
                    val name = account.displayName.ifBlank { account.address }
                    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
                    val hue = avatarColor(account.address, account.displayName, palette.isDark)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                            .clickable(enabled = !busy) {
                                scope.launch {
                                    busy = true
                                    error = null
                                    selected = account
                                    runCatching {
                                        val token = SignInWithGrapsee.bearer(context, account)
                                        SignInWithGrapsee.approve(context, sessionId, token, false)
                                    }.onSuccess { result ->
                                        if (result == "consent_required") consent = true
                                        else {
                                            SignInWithGrapsee.openRedirect(context, result)
                                            onClose()
                                        }
                                    }.onFailure { error = it.message }
                                    busy = false
                                }
                            }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(avatarFill(hue)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(initial, color = AvatarInk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                name,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                account.address,
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text("Continue ›", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = palette.primaryText)
                    }
                }
            } else {
                selected?.let { account ->
                    val name = account.displayName.ifBlank { account.address }
                    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
                    val hue = avatarColor(account.address, account.displayName, palette.isDark)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.softFill)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(avatarFill(hue)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(initial, color = AvatarInk, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                        Column {
                            Text(name, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                            Text(account.address, fontSize = 12.sp, color = palette.textSecondary)
                        }
                    }
                }
                request?.let { loadedRequest ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Permissions requested",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                        )
                        val sortedScopes = loadedRequest.scopes.sortedWith(
                            compareByDescending { it.sensitivity == "sensitive" }
                        )
                        sortedScopes.forEach { scopeItem ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(
                                    Modifier
                                        .padding(top = 6.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (scopeItem.sensitivity == "sensitive") palette.primarySolid
                                            else palette.border
                                        ),
                                )
                                Column {
                                    Text(scopeItem.description, fontSize = 13.sp, color = palette.textPrimary)
                                    Text(scopeItem.name, fontSize = 11.sp, color = palette.textTertiary)
                                }
                            }
                        }
                    }
                }
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && selected != null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primarySolid,
                        contentColor = palette.onPrimary,
                    ),
                    onClick = {
                        val account = selected ?: return@Button
                        scope.launch {
                            busy = true
                            runCatching {
                                val token = SignInWithGrapsee.bearer(context, account)
                                SignInWithGrapsee.approve(context, sessionId, token, true)
                            }.onSuccess {
                                if (it != "consent_required") {
                                    SignInWithGrapsee.openRedirect(context, it)
                                    onClose()
                                }
                            }.onFailure { error = it.message }
                            busy = false
                        }
                    },
                ) {
                    Text("Allow")
                }
            }

            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                onClick = {
                    scope.launch {
                        runCatching { SignInWithGrapsee.deny(sessionId) }
                            .onSuccess {
                                SignInWithGrapsee.openRedirect(context, it)
                                onClose()
                            }
                            .onFailure { error = it.message }
                    }
                },
            ) {
                Text("Cancel", color = palette.textPrimary)
            }
        }
    }
}
