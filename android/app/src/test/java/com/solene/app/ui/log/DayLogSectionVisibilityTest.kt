package com.solene.app.ui.log

import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.TestResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DayLogSectionVisibilityTest {

    private val empty = DayLogUiState(date = LocalDate.of(2026, 1, 1))
    private val allHidden = DayLogSection.entries.map { it.name }.toSet()

    @Test
    fun notHiddenIsShown() {
        DayLogSection.entries.forEach { assertTrue(it.isShown(emptySet(), empty)) }
    }

    @Test
    fun hiddenAndEmptyIsHidden() {
        DayLogSection.entries.forEach { assertFalse(it.name, it.isShown(allHidden, empty)) }
    }

    @Test
    fun hiddenWithDataIsShown() {
        assertTrue(DayLogSection.MOOD.isShown(allHidden, empty.copy(moods = setOf(Mood.entries.first()))))
        assertTrue(DayLogSection.TESTS.isShown(allHidden, empty.copy(pregnancyTest = TestResult.entries.first())))
        assertTrue(DayLogSection.NOTE.isShown(allHidden, empty.copy(note = "hi")))
        assertFalse(DayLogSection.NOTE.isShown(allHidden, empty.copy(note = "  ")))
    }
}
