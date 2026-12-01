package com.solene.app.ui.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DayLogTagDraftTest {

    @Test
    fun typedButNotAddedTagIsSaved() {
        assertEquals(listOf("gym", "travel"), tagsForSave(setOf("travel"), "gym", emptyList()))
    }

    @Test
    fun blankDraftAddsNothing() {
        assertEquals(listOf("travel"), tagsForSave(setOf("travel"), "   ", emptyList()))
    }

    @Test
    fun draftReusesExistingSpellingAndSkipsDuplicates() {
        assertEquals(
            listOf("Gym", "travel"),
            tagsForSave(setOf("travel"), " gym ", listOf("Gym")),
        )
    }

    @Test
    fun semicolonOnlyDraftDoesNotCountAsUnsavedChange() {
        val loaded = DayLogUiState(date = LocalDate.of(2026, 10, 1))
        assertFalse(loaded.copy(tagDraft = ";").hasUnsavedChangesFrom(loaded))
        assertFalse(loaded.copy(tagDraft = " ; ; ").hasUnsavedChangesFrom(loaded))
        assertTrue(loaded.copy(tagDraft = "gym").hasUnsavedChangesFrom(loaded))
    }
}
