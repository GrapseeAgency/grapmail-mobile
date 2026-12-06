package com.grapsee.grapmail.logic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grapsee.grapmail.R
import com.grapsee.grapmail.data.Api
import com.grapsee.grapmail.data.ApiException
import com.grapsee.grapmail.data.CreateRequest
import com.grapsee.grapmail.ui.i18n.CoreStrings
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * The signup wizard's single source of truth. Every step validates locally
 * with the backend's own rules, then the final step creates the real account
 * and signs it in — the same two calls the website makes.
 */
class SignUpViewModel : ViewModel() {

    data class HandleState(
        val status: Status = Status.Idle,
        val message: String? = null,
        val suggestion: String? = null,
    ) {
        enum class Status { Idle, Checking, Available, Taken, Invalid, Unknown }
    }

    data class UiState(
        val step: Int = 1,                    // 1..5 wizard steps
        val firstName: String = "",
        val lastName: String = "",
        val bMonth: String = "",
        val bDay: String = "",
        val bYear: String = "",
        val birthdayIso: String? = null,
        val gender: String? = null,
        val photoUri: String? = null,
        val photoBytes: ByteArray? = null,
        val photoSaved: Boolean = false,
        val chosenHandle: String = "",
        val customHandle: String = "",
        val customOpen: Boolean = false,
        val handleState: HandleState = HandleState(),
        val suggestions: List<String> = emptyList(),
        val suggestionsLoading: Boolean = false,
        val password: String = "",
        val confirm: String = "",
        val termsRead: Boolean = false,
        val termsAgreed: Boolean = false,
        val creating: Boolean = false,
        val error: String? = null,
        // set once the account exists
        val createdAddress: String? = null,
        val createdName: String? = null,
        val humanVerified: Boolean = false,
        // Human-verification gate (2026-11-17): server-confirmed only.
        val humanVerifying: Boolean = false,
        val humanVerifyError: String? = null,
        val humanVerificationId: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    private var checkJob: Job? = null
    // Monotonic token for the debounced handle check: a result may only be
    // applied while it still matches the latest typed handle, so a cancelled
    // or superseded request can never write stale state.
    private var checkToken = 0L

    fun update(transform: UiState.() -> UiState) { _state.value = _state.value.transform() }

    /** Step 3: build + live-check suggestions from the name, like the web wizard. */
    fun loadSuggestions() {
        val s = _state.value
        val candidates = Validators.handleCandidates(s.firstName, s.lastName).take(6)
        if (candidates.isEmpty()) return
        viewModelScope.launch {
            update { copy(suggestionsLoading = true, suggestions = emptyList()) }
            val available = mutableListOf<String>()
            var unreachable = false
            for (c in candidates) {
                if (available.size >= 2) break
                try {
                    if (Api.checkHandle(c).available) available.add(c)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) { unreachable = true }
            }
            update {
                copy(
                    suggestionsLoading = false,
                    suggestions = when {
                        available.isNotEmpty() -> available
                        unreachable -> candidates.take(2)
                        else -> emptyList()
                    },
                )
            }
        }
    }

    /** Step 3: custom handle live-check with the same 450ms debounce as the site. */
    fun onCustomHandleChange(raw: String) {
        val cleaned = Validators.handleChars(raw).take(30)
        update { copy(customHandle = cleaned, customOpen = true, chosenHandle = "") }
        checkJob?.cancel()
        if (cleaned.length < 3) {
            update { copy(handleState = HandleState()) }
            return
        }
        update { copy(handleState = HandleState(HandleState.Status.Checking)) }
        val token = ++checkToken
        checkJob = viewModelScope.launch {
            delay(450)
            try {
                val resp = Api.checkHandle(cleaned)
                if (token != checkToken) return@launch // superseded by newer typing
                update {
                    copy(
                        handleState = when {
                            resp.available -> HandleState(HandleState.Status.Available)
                            resp.suggestion != null -> HandleState(HandleState.Status.Taken, resp.reason, resp.suggestion)
                            else -> HandleState(HandleState.Status.Invalid, resp.reason ?: CoreStrings.get(R.string.core_signup_handle_unusable) { "That address cannot be used." }, null)
                        },
                        chosenHandle = if (resp.available) cleaned else "",
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e // cancellation is not a network failure — never write Unknown for it
            } catch (_: Exception) {
                if (token != checkToken) return@launch
                update { copy(handleState = HandleState(HandleState.Status.Unknown), chosenHandle = cleaned) }
            }
        }
    }

    fun pickSuggestion(handle: String) {
        checkJob?.cancel()
        update { copy(chosenHandle = handle, customOpen = false, handleState = HandleState(HandleState.Status.Available), error = null) }
    }

    /** Step 5: create the real account, then sign it in immediately. */
    fun createAccount(onCreated: (address: String, name: String) -> Unit, onError: (String) -> Unit) {
        val s = _state.value
        if (s.creating) return
        if (!s.termsAgreed) { onError(CoreStrings.get(R.string.core_signup_terms_required) { "Please read and agree to the terms to continue." }); return }
        val verificationId = s.humanVerificationId
        if (!s.humanVerified || verificationId.isNullOrBlank()) {
            onError(CoreStrings.get(R.string.core_signup_human_required) { "Complete the human verification check to continue." })
            return
        }
        update { copy(creating = true, error = null) }
        viewModelScope.launch {
            try {
                val resp = Api.createAccount(
                    CreateRequest(
                        name = "${s.firstName.trim()} ${s.lastName.trim()}".trim(),
                        firstName = s.firstName.trim(),
                        lastName = s.lastName.trim(),
                        birthday = s.birthdayIso,
                        gender = s.gender,
                        grapmailHandle = s.chosenHandle.ifBlank { null },
                        password = s.password,
                        acceptedTerms = true,
                        avatarPhoto = s.photoBytes?.let {
                            "data:image/png;base64," + android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP)
                        },
                        accountType = "USER",
                        humanVerificationId = verificationId,
                    )
                )
                // The gateway envelope answers `grapmail` (and no account
                // object); the old local route answered `account.address`.
                val fullName = "${s.firstName.trim()} ${s.lastName.trim()}".trim()
                val address = resp.addressOrNull
                if (!resp.success || address == null) {
                    throw ApiException(200, resp.code, resp.error
                        ?: CoreStrings.get(R.string.core_signup_create_failed) { "Could not create the account. Please try again." })
                }
                update {
                    copy(creating = false, createdAddress = address, createdName = resp.account?.name ?: fullName,
                        photoSaved = resp.avatarSaved)
                }
                onCreated(address, resp.account?.name ?: fullName)
            } catch (e: ApiException) {
                update { copy(creating = false) }
                // A spent or expired verification must not outlive its receipt:
                // the stale verdict would keep passing the Continue gate and the
                // bridge's idempotency guard for a check the server has already
                // refused — the retry the copy below asks for could never happen.
                if (e.code == "HUMAN_VERIFICATION_REQUIRED") {
                    update { copy(humanVerified = false, humanVerificationId = null, humanVerifyError = null) }
                }
                onError(
                    when (e.code) {
                        "HANDLE_TAKEN" -> CoreStrings.get(R.string.core_signup_handle_taken) { "That GrapMail address is already taken. Try another one." }
                        // The server names which rule failed; the gate above already
                        // mirrors the full policy, so this is the rare fallback and
                        // should say what the route actually said, not a hardcoded
                        // length message that is wrong for a missing letter or symbol.
                        "WEAK_PASSWORD" -> e.message ?: CoreStrings.get(R.string.core_signup_weak_password) { "Use at least 8 characters with a letter, a number and a symbol." }
                        "INVALID_NAME" -> CoreStrings.get(R.string.core_signup_invalid_name) { "Enter your full name (at least 2 characters)." }
                        "HUMAN_VERIFICATION_REQUIRED" -> CoreStrings.get(R.string.core_signup_verification_expired) { "Your verification expired or was already used — complete the check again." }
                        else -> e.message ?: CoreStrings.get(R.string.core_signup_create_failed) { "Could not create the account. Please try again." }
                    }
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                update { copy(creating = false) }
                onError(CoreStrings.get(R.string.core_network_error_try_again) { "Network error. Please try again." })
            }
        }
    }

    /**
     * Human verification (2026-11-17 overhaul): exchange the reCAPTCHA token
     * received from the checkpoint page's JS bridge for a server verdict.
     * Until {success:true} comes back, the screen keeps Continue off.
     * Idempotent: duplicate bridge deliveries are ignored.
     */
    fun submitHumanVerification(token: String) {
        if (token.isBlank()) return
        if (_state.value.humanVerified || _state.value.humanVerifying) return
        update { copy(humanVerifying = true, humanVerifyError = null) }
        viewModelScope.launch {
            try {
                val resp = Api.verifyHuman(token)
                val verificationId = resp.verificationId
                if (resp.success && !verificationId.isNullOrBlank()) {
                    update {
                        copy(
                            humanVerifying = false,
                            humanVerified = true,
                            humanVerificationId = verificationId,
                        )
                    }
                } else {
                    update { copy(humanVerifying = false, humanVerifyError = CoreStrings.get(R.string.core_signup_verify_failed_retry) { "Verification failed — please try again." }) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: ApiException) {
                val message = when {
                    e.status >= 500 -> CoreStrings.get(R.string.core_signup_verify_unavailable) { "The verification service is temporarily unavailable. Try a new challenge in a moment." }
                    e.status == 429 -> CoreStrings.get(R.string.core_signup_verify_rate_limited) { "Too many verification attempts. Wait a moment and try again." }
                    else -> CoreStrings.get(R.string.core_signup_verify_failed_new) { "Verification failed. Get a new challenge and try again." }
                }
                update { copy(humanVerifying = false, humanVerifyError = message) }
            } catch (e: Exception) {
                update { copy(humanVerifying = false, humanVerifyError = CoreStrings.get(R.string.core_signup_verify_incomplete) { "Could not complete verification. Get a new challenge and try again." }) }
            }
        }
    }
}
