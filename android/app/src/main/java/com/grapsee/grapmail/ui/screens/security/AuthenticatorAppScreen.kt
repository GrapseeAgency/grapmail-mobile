package com.grapsee.grapmail.ui.screens.security

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grapsee.grapmail.R
import com.grapsee.grapmail.data.Api
import com.grapsee.grapmail.data.ApiException
import com.grapsee.grapmail.data.SessionStore
import com.grapsee.grapmail.data.TotpStartResponse
import com.grapsee.grapmail.ui.components.AccountLink
import com.grapsee.grapmail.ui.components.AccountScreen
import com.grapsee.grapmail.ui.components.AppTextField
import com.grapsee.grapmail.ui.components.CodeCells
import com.grapsee.grapmail.ui.components.GMAutofill
import com.grapsee.grapmail.ui.components.GradientButton
import com.grapsee.grapmail.ui.components.InfoCard
import com.grapsee.grapmail.ui.components.ListSkeleton
import com.grapsee.grapmail.ui.components.StatusChip
import com.grapsee.grapmail.ui.theme.LocalPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The authenticator-app (TOTP) factor, the half the web account page has had
 * and Android had no way to reach: the sign-in route challenges a TOTP account
 * first, so without an entry here an account that turned it on elsewhere could
 * not manage it on the phone.
 *
 * Two states, one screen, because they are the same fact read two ways:
 *  - off: prove the password, scan (or type) the one-time secret, confirm a code
 *  - on: prove the password AND a current code to turn it off
 *
 * The secret and QR are shown once, held only in this screen's memory, and
 * discarded on confirm/cancel/leave. The server keeps ciphertext and can never
 * show them again, so the copy says so rather than pretending a reload will.
 *
 * Layout is direction-agnostic (start/end, centred QR) so the Arabic and Urdu
 * builds mirror it without a second arrangement.
 */
@Composable
fun AuthenticatorAppScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current

    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(false) }
    var enabledAt by remember { mutableStateOf<String?>(null) }
    var enrollment by remember { mutableStateOf<TotpStartResponse?>(null) }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    suspend fun load() {
        loading = true
        failed = false
        try {
            val token = SessionStore.token(context) ?: run { failed = true; return }
            val profile = Api.profile(token).profile
            enabled = profile?.totpEnabled == true
            enabledAt = profile?.totpEnabledAt
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    /** The one error line: the server's sentence when it has one, else the app's. */
    fun showFailure(e: Throwable) {
        error = when (e) {
            is ApiException -> e.message
            else -> context.getString(R.string.acct_network_error)
        }
    }

    fun start() {
        if (busy || password.isBlank()) return
        busy = true; error = null; notice = null
        scope.launch {
            try {
                val token = SessionStore.token(context)
                    ?: throw IllegalStateException(context.getString(R.string.acct_sign_in_again))
                val resp = Api.totpStart(token, password)
                if (!resp.success) {
                    error = resp.error ?: context.getString(R.string.acct_authenticator_setup_failed)
                    return@launch
                }
                enrollment = resp
                password = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showFailure(e)
            } finally {
                busy = false
            }
        }
    }

    fun confirm() {
        if (busy || code.length != 6) return
        busy = true; error = null; notice = null
        scope.launch {
            try {
                val token = SessionStore.token(context)
                    ?: throw IllegalStateException(context.getString(R.string.acct_sign_in_again))
                val resp = Api.totpConfirm(token, code)
                if (resp.success) {
                    enabled = true
                    enabledAt = null
                    enrollment = null
                    code = ""
                    notice = resp.message ?: context.getString(R.string.acct_authenticator_enabled_note)
                } else {
                    error = resp.error ?: context.getString(R.string.acct_authenticator_code_rejected)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showFailure(e)
            } finally {
                busy = false
            }
        }
    }

    fun disable() {
        if (busy || password.isBlank() || code.length != 6) return
        busy = true; error = null; notice = null
        scope.launch {
            try {
                val token = SessionStore.token(context)
                    ?: throw IllegalStateException(context.getString(R.string.acct_sign_in_again))
                val resp = Api.totpDisable(token, password, code)
                if (resp.success) {
                    enabled = false
                    enabledAt = null
                    password = ""
                    code = ""
                    notice = resp.message ?: context.getString(R.string.acct_authenticator_disabled_note)
                } else {
                    error = resp.error ?: context.getString(R.string.acct_authenticator_code_rejected)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showFailure(e)
            } finally {
                busy = false
            }
        }
    }

    AccountScreen(
        onBack = onBack,
        illustration = if (enabled) "ill_sec_authenticator_enabled" else "ill_sec_authenticator",
        illustrationWidth = 150,
        title = stringResource(R.string.acct_authenticator_app),
        body = if (enabled) stringResource(R.string.acct_authenticator_on_body)
        else stringResource(R.string.acct_authenticator_off_body),
        footer = {
            Column {
                when {
                    loading -> Unit
                    failed -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        AccountLink(stringResource(R.string.states_retry), { scope.launch { load() } })
                    }
                    enabled -> {
                        DestructiveButton(
                            stringResource(R.string.acct_authenticator_turn_off),
                            onClick = { disable() },
                            enabled = password.isNotBlank() && code.length == 6,
                            busy = busy,
                        )
                    }
                    enrollment != null -> {
                        GradientButton(
                            stringResource(R.string.acct_authenticator_confirm),
                            onClick = { confirm() },
                            enabled = code.length == 6,
                            busy = busy,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            AccountLink(stringResource(R.string.acct_cancel), {
                                enrollment = null
                                code = ""
                                error = null
                            })
                        }
                    }
                    else -> {
                        GradientButton(
                            stringResource(R.string.acct_authenticator_start),
                            onClick = { start() },
                            enabled = password.isNotBlank(),
                            busy = busy,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        },
    ) {
        when {
            loading -> ListSkeleton(rows = 2, avatar = false, label = stringResource(R.string.acct_checking_your_account))
            failed -> Column {
                Text(
                    stringResource(R.string.acct_authenticator_load_failed),
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )
            }
            enabled -> {
                InfoCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusChip(stringResource(R.string.acct_enabled), com.grapsee.grapmail.ui.components.ChipTone.Success)
                        enabledAt?.takeIf { it.isNotBlank() }?.let {
                            Text(
                                stringResource(R.string.acct_authenticator_on_since, it.take(10)),
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.acct_authenticator_disable_body),
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.textSecondary,
                    )
                }
                Spacer(Modifier.height(14.dp))
                AppTextField(
                    label = stringResource(R.string.acct_password),
                    value = password,
                    onValueChange = { password = it },
                    password = true,
                    hint = stringResource(R.string.acct_enter_your_password),
                    autofill = GMAutofill.Password,
                )
                Spacer(Modifier.height(14.dp))
                CodeCells(
                    length = 6,
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit).take(6); error = null },
                    autofill = GMAutofill.OneTimeCode,
                )
            }
            enrollment != null -> {
                val shown = enrollment!!
                val qr = remember(shown.qrDataUrl) { decodeQrDataUrl(shown.qrDataUrl) }
                Text(
                    stringResource(R.string.acct_authenticator_scan_body),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.height(12.dp))
                if (qr != null) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Image(
                            bitmap = qr,
                            contentDescription = stringResource(R.string.acct_authenticator_qr_description),
                            modifier = Modifier
                                .size(200.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(10.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
                Text(
                    stringResource(R.string.acct_authenticator_manual_key),
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.height(6.dp))
                SelectionContainer {
                    Text(
                        shown.secret.orEmpty(),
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
                Spacer(Modifier.height(16.dp))
                CodeCells(
                    length = 6,
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit).take(6); error = null },
                    autofill = GMAutofill.OneTimeCode,
                )
            }
            else -> {
                Text(
                    stringResource(R.string.acct_authenticator_start_body),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.height(14.dp))
                AppTextField(
                    label = stringResource(R.string.acct_password),
                    value = password,
                    onValueChange = { password = it },
                    password = true,
                    hint = stringResource(R.string.acct_enter_your_password),
                    autofill = GMAutofill.Password,
                )
            }
        }
        if (notice != null) {
            Spacer(Modifier.height(10.dp))
            Text(notice ?: "", fontSize = 13.sp, color = palette.success, modifier = Modifier.fillMaxWidth())
        }
        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Text(error ?: "", fontSize = 13.sp, color = palette.error, modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * The server draws the QR itself as a data: URL. Decoding it here keeps the app
 * free of a QR library and of any image fetcher that would treat a data: URL as
 * a network source. Null (no QR, or an unreadable payload) simply hides the
 * image: the secret below it is still the complete enrollment.
 */
private fun decodeQrDataUrl(dataUrl: String?): ImageBitmap? {
    if (dataUrl == null || !dataUrl.startsWith("data:image/")) return null
    val marker = dataUrl.indexOf("base64,")
    if (marker < 0) return null
    return try {
        val bytes = android.util.Base64.decode(
            dataUrl.substring(marker + "base64,".length),
            android.util.Base64.DEFAULT,
        )
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}
