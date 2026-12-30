package com.grapsee.grapmail.ui.screens.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.grapsee.grapmail.data.SessionSnapshot
import com.grapsee.grapmail.logic.NativeSignInRequest
import com.grapsee.grapmail.logic.SignInWithGrapsee
import kotlinx.coroutines.launch

@Composable
fun SignInWithGrapseeOverlay(
    sessionId: String,
    onClose: () -> Unit,
    onNeedSignIn: () -> Unit,
) {
    val context = LocalContext.current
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

    Column(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0x99000000)).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(16.dp))
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Sign in with Grapsee")
            Text(request?.clientName?.let { "$it wants to use a GrapMail account." } ?: "Loading the request…")
            request?.let { loadedRequest ->
                Text("Requested access: ${loadedRequest.scopes.joinToString().ifBlank { "none listed" }}")
                Text("Returns to: ${loadedRequest.redirectUri.ifBlank { "the requesting app" }}")
            }
            error?.let { Text(it) }
            if (loaded && accounts.isEmpty() && error == null) {
                Text("Sign in to GrapMail first, then return to this request.")
                Button(enabled = !busy, onClick = onNeedSignIn) { Text("Sign in to GrapMail") }
            }
            accounts.forEach { account ->
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = !busy) {
                        scope.launch {
                            busy = true
                            error = null
                            selected = account
                            runCatching {
                                val token = SignInWithGrapsee.bearer(context, account)
                                SignInWithGrapsee.approve(context, sessionId, token, consent)
                            }.onSuccess { result ->
                                if (result == "consent_required") consent = true
                                else {
                                    SignInWithGrapsee.openRedirect(context, result)
                                    onClose()
                                }
                            }.onFailure { error = it.message }
                            busy = false
                        }
                    }.padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(account.displayName.ifBlank { account.address })
                        Text(account.address)
                    }
                    Text("Continue")
                }
            }
            if (consent) {
                Button(enabled = !busy, onClick = {
                    val account = selected ?: return@Button
                    scope.launch {
                        busy = true
                        runCatching {
                            val token = SignInWithGrapsee.bearer(context, account)
                            SignInWithGrapsee.approve(context, sessionId, token, true)
                        }
                            .onSuccess {
                                if (it != "consent_required") {
                                    SignInWithGrapsee.openRedirect(context, it)
                                    onClose()
                                }
                            }
                            .onFailure { error = it.message }
                        busy = false
                    }
                }) { Text("Allow") }
            }
            OutlinedButton(enabled = !busy, onClick = {
                scope.launch {
                    runCatching { SignInWithGrapsee.deny(sessionId) }
                        .onSuccess {
                            SignInWithGrapsee.openRedirect(context, it)
                            onClose()
                        }
                        .onFailure { error = it.message }
                }
            }) { Text("Cancel") }
        }
    }
}
