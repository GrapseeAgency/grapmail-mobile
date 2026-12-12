package com.grapsee.grapmail.logic

import com.grapsee.grapmail.data.AppPasswordDto

/**
 * The app-passwords screen's state and its single transition function
 * (ui/screens/security/AppPasswordsScreen.kt).
 *
 * Kept out of the composable so the parts that are easy to get wrong are
 * testable without a device: the one-time secret exists only in this state
 * (never in prefs, a saved-state bundle or a log), a reload never brings it
 * back, and the account password is dropped the moment the create request has
 * been made.
 */
data class AppPasswordsState(
    /** Null until the first list read answers; an empty list is a real answer. */
    val items: List<AppPasswordDto>? = null,
    val loading: Boolean = true,
    val failed: Boolean = false,
    val label: String = "",
    val password: String = "",
    val creating: Boolean = false,
    /** The row a revoke is in flight for, or null. */
    val busyId: String? = null,
    val error: String? = null,
    val notice: String? = null,
    /** The one-time secret from the create response. Screen state only. */
    val secret: String? = null,
    /** The row awaiting revoke confirmation. */
    val revokeTarget: AppPasswordDto? = null,
) {
    val canCreate: Boolean
        get() = !creating &&
            label.trim().isNotEmpty() &&
            label.trim().length <= MAX_LABEL &&
            password.isNotEmpty()

    companion object {
        /** The server's own limit (auth-app-passwords.ts: label.length > 64 is refused). */
        const val MAX_LABEL = 64
    }
}

sealed interface AppPasswordsEvent {
    data object LoadStarted : AppPasswordsEvent
    data class Loaded(val items: List<AppPasswordDto>) : AppPasswordsEvent
    data class LoadFailed(val message: String?) : AppPasswordsEvent
    data class LabelChanged(val value: String) : AppPasswordsEvent
    data class PasswordChanged(val value: String) : AppPasswordsEvent
    data object CreateStarted : AppPasswordsEvent
    data class CreateFailed(val message: String?) : AppPasswordsEvent
    data class Created(val item: AppPasswordDto, val secret: String, val notice: String?) : AppPasswordsEvent
    data object SecretDismissed : AppPasswordsEvent
    data class RevokeRequested(val item: AppPasswordDto) : AppPasswordsEvent
    data object RevokeCancelled : AppPasswordsEvent
    data class RevokeStarted(val id: String) : AppPasswordsEvent
    data class RevokeFailed(val message: String?) : AppPasswordsEvent
    data class Revoked(val id: String, val notice: String?) : AppPasswordsEvent
}

fun reduceAppPasswords(state: AppPasswordsState, event: AppPasswordsEvent): AppPasswordsState = when (event) {
    AppPasswordsEvent.LoadStarted ->
        state.copy(loading = true, failed = false, error = null)

    is AppPasswordsEvent.Loaded ->
        state.copy(items = event.items, loading = false, failed = false)

    // The list already on screen stays: a failed refresh must not look like
    // "you have no app passwords".
    is AppPasswordsEvent.LoadFailed ->
        state.copy(loading = false, failed = true, error = event.message)

    // Capped here, not only in the field, so the limit holds however the
    // event is produced.
    is AppPasswordsEvent.LabelChanged ->
        state.copy(label = event.value.take(AppPasswordsState.MAX_LABEL), error = null)

    is AppPasswordsEvent.PasswordChanged ->
        state.copy(password = event.value, error = null)

    AppPasswordsEvent.CreateStarted ->
        state.copy(creating = true, error = null, notice = null)

    is AppPasswordsEvent.CreateFailed ->
        state.copy(creating = false, error = event.message)

    is AppPasswordsEvent.Created ->
        state.copy(
            creating = false,
            // The secret is the point of the response: it is held for the
            // person to copy, and only SecretDismissed clears it.
            secret = event.secret,
            label = "",
            // Never keep the account password after the request.
            password = "",
            // Newest first, matching the server's order; filterNot keeps a
            // late list read from duplicating the row.
            items = listOf(event.item) + state.items.orEmpty().filterNot { it.id == event.item.id },
            notice = event.notice,
            error = null,
        )

    AppPasswordsEvent.SecretDismissed ->
        state.copy(secret = null)

    is AppPasswordsEvent.RevokeRequested ->
        state.copy(revokeTarget = event.item, error = null)

    AppPasswordsEvent.RevokeCancelled ->
        state.copy(revokeTarget = null)

    is AppPasswordsEvent.RevokeStarted ->
        state.copy(busyId = event.id, error = null)

    is AppPasswordsEvent.RevokeFailed ->
        state.copy(busyId = null, error = event.message)

    is AppPasswordsEvent.Revoked ->
        state.copy(
            busyId = null,
            revokeTarget = null,
            items = state.items?.filterNot { it.id == event.id },
            notice = event.notice,
        )
}
