package com.grapsee.grapmail.logic

import com.grapsee.grapmail.data.AppPasswordDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app-passwords state machine: what the screen may show, and what it must
 * forget. The one-time secret is the case worth a test of its own, because the
 * server cannot show it again.
 */
class AppPasswordsReducerTest {

    private fun row(id: String, label: String = "Work laptop") =
        AppPasswordDto(id = id, label = label, prefix = "gmp_abc12345", createdAt = "2026-12-01T10:00:00.000Z")

    private fun reduce(vararg events: AppPasswordsEvent, from: AppPasswordsState = AppPasswordsState()) =
        events.fold(from) { state, event -> reduceAppPasswords(state, event) }

    @Test
    fun loadSuccessFillsTheListAndStopsTheSpinner() {
        val state = reduce(
            AppPasswordsEvent.LoadStarted,
            AppPasswordsEvent.Loaded(listOf(row("1"), row("2"))),
        )
        assertEquals(listOf("1", "2"), state.items?.map { it.id })
        assertFalse(state.loading)
        assertFalse(state.failed)
    }

    @Test
    fun loadFailureKeepsTheListAlreadyOnScreen() {
        val state = reduce(
            AppPasswordsEvent.Loaded(listOf(row("1"))),
            AppPasswordsEvent.LoadStarted,
            AppPasswordsEvent.LoadFailed("HTTP 500"),
        )
        // A failed refresh is not "you have no app passwords".
        assertEquals(listOf("1"), state.items?.map { it.id })
        assertTrue(state.failed)
        assertFalse(state.loading)
        assertEquals("HTTP 500", state.error)
    }

    @Test
    fun labelIsCappedAtTheServerLimitAndCanCreateNeedsBothFields() {
        assertFalse(AppPasswordsState().canCreate)
        val withLabel = reduce(AppPasswordsEvent.LabelChanged("  Work laptop  "))
        assertFalse("a password is still required", withLabel.canCreate)

        val ready = reduce(AppPasswordsEvent.LabelChanged("  Work laptop  "), AppPasswordsEvent.PasswordChanged("hunter2"))
        assertTrue(ready.canCreate)

        val long = reduce(AppPasswordsEvent.LabelChanged("x".repeat(100)))
        assertEquals(AppPasswordsState.MAX_LABEL, long.label.length)
    }

    @Test
    fun createdHoldsTheSecretClearsTheFormAndPrependsTheRow() {
        val state = reduce(
            AppPasswordsEvent.Loaded(listOf(row("old"))),
            AppPasswordsEvent.LabelChanged("New client"),
            AppPasswordsEvent.PasswordChanged("account password"),
            AppPasswordsEvent.CreateStarted,
            AppPasswordsEvent.Created(row("new"), "gmp_secretonce", "created"),
        )
        assertEquals("gmp_secretonce", state.secret)
        assertEquals(listOf("new", "old"), state.items?.map { it.id })
        assertEquals("", state.label)
        // The account password is dropped as soon as the request has been made.
        assertEquals("", state.password)
        assertFalse(state.creating)
        assertEquals("created", state.notice)
    }

    @Test
    fun createdDoesNotDuplicateARowALateListReadAlreadyHas() {
        val state = reduce(
            AppPasswordsEvent.Loaded(listOf(row("new"), row("old"))),
            AppPasswordsEvent.Created(row("new"), "gmp_secretonce", null),
        )
        assertEquals(listOf("new", "old"), state.items?.map { it.id })
    }

    @Test
    fun secretIsKeptAcrossReloadsAndClearedOnlyByDismissingIt() {
        val created = reduce(AppPasswordsEvent.Created(row("1"), "gmp_secretonce", null))
        val reloaded = reduceAppPasswords(created, AppPasswordsEvent.Loaded(listOf(row("1"))))
        assertEquals("gmp_secretonce", reloaded.secret)

        val dismissed = reduceAppPasswords(reloaded, AppPasswordsEvent.SecretDismissed)
        assertNull(dismissed.secret)
        // And a later reload cannot bring it back: nothing holds it any more.
        assertNull(reduceAppPasswords(dismissed, AppPasswordsEvent.Loaded(listOf(row("1")))).secret)
    }

    @Test
    fun revokeFlowRemovesTheRowAndClosesTheDialog() {
        val state = reduce(
            AppPasswordsEvent.Loaded(listOf(row("1"), row("2"))),
            AppPasswordsEvent.RevokeRequested(row("1")),
            AppPasswordsEvent.RevokeStarted("1"),
            AppPasswordsEvent.Revoked("1", "revoked"),
        )
        assertEquals(listOf("2"), state.items?.map { it.id })
        assertNull(state.revokeTarget)
        assertNull(state.busyId)
        assertEquals("revoked", state.notice)
    }

    @Test
    fun revokeFailureKeepsTheRowAndReportsIt() {
        val state = reduce(
            AppPasswordsEvent.Loaded(listOf(row("1"))),
            AppPasswordsEvent.RevokeRequested(row("1")),
            AppPasswordsEvent.RevokeStarted("1"),
            AppPasswordsEvent.RevokeFailed("offline"),
        )
        assertEquals(listOf("1"), state.items?.map { it.id })
        assertNull(state.busyId)
        assertEquals("offline", state.error)
    }
}
