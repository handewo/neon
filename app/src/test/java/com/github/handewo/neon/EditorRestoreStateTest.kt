package com.github.handewo.neon

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorRestoreStateTest {

    @Test
    fun savingIsNotAllowedBeforeTheStoredStatusIsHandled() {
        val state = EditorRestoreState()

        assertFalse(state.isLoaded)

        state.markLoaded()

        assertTrue(state.isLoaded)
    }

    @Test
    fun aUserEditKeepsTheUsersValueOfThatField() {
        val state = EditorRestoreState()

        state.onEdited(EditorField.TEXT)

        assertFalse(state.shouldRestore(EditorField.TEXT))
        assertTrue(state.shouldRestore(EditorField.SPEED))
    }

    @Test
    fun restoredInstanceStateIsNotAUserEdit() {
        val state = EditorRestoreState()

        // What onRestoreInstanceState does: view state fires the switch listeners and the
        // text watcher, then the activity writes the saved text.
        state.withStoredValues {
            state.onEdited(EditorField.CUTOUT)
            state.onEdited(EditorField.TEXT)
        }

        assertTrue(state.shouldRestore(EditorField.CUTOUT))
        assertTrue(state.shouldRestore(EditorField.TEXT))
    }

    @Test
    fun aUserEditMadeBeforeStoredValuesAreAppliedStillWins() {
        val state = EditorRestoreState()

        state.onEdited(EditorField.TEXT)
        state.withStoredValues { state.onEdited(EditorField.SPEED) }

        assertFalse(state.shouldRestore(EditorField.TEXT))
        assertTrue(state.shouldRestore(EditorField.SPEED))
    }

    @Test
    fun userEditsAreTrackedAgainAfterStoredValuesWereApplied() {
        val state = EditorRestoreState()

        state.withStoredValues { state.onEdited(EditorField.CUTOUT) }
        state.onEdited(EditorField.SPEED)

        assertTrue(state.shouldRestore(EditorField.CUTOUT))
        assertFalse(state.shouldRestore(EditorField.SPEED))
    }

    @Test
    fun userEditsAreTrackedAgainWhenApplyingStoredValuesFails() {
        val state = EditorRestoreState()

        try {
            state.withStoredValues { throw IllegalStateException("apply failed") }
        } catch (e: IllegalStateException) {
            // Expected: the activity crashes on this, the editor state must not mask it.
        }

        state.onEdited(EditorField.TEXT)

        assertFalse(state.shouldRestore(EditorField.TEXT))
        assertFalse(state.isLoaded)
    }
}
