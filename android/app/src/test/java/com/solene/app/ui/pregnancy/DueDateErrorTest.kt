package com.solene.app.ui.pregnancy

import com.solene.app.R
import com.solene.app.text.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class DueDateErrorTest {

    private val today = LocalDate.of(2026, 12, 25)

    @Test
    fun aDueDateFitsBetweenTwoWeeksAgoAndFortyWeeksAhead() {
        assertNull(dueDateError(today, today))
        assertNull(dueDateError(today.plusDays(280), today))
        assertNull(dueDateError(today.minusDays(14), today))
        assertEquals(text(R.string.pregnancy_due_too_far), dueDateError(today.plusDays(281), today))
        assertEquals(text(R.string.pregnancy_due_too_old), dueDateError(today.minusDays(15), today))
    }
}
