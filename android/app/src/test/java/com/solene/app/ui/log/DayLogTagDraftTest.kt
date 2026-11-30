package com.solene.app.ui.log

import org.junit.Assert.assertEquals
import org.junit.Test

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
}
