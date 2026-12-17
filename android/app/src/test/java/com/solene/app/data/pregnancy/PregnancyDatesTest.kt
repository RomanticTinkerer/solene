package com.solene.app.data.pregnancy

import com.solene.app.data.datastore.PregnancyRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PregnancyDatesTest {

    private val lmp = LocalDate.of(2026, 2, 1)
    private val defaultDue = LocalDate.of(2026, 11, 8) // 280 days after 2026-02-01

    @Test
    fun dueDateDefaultsTo280DaysFromLastPeriodAndRoundTrips() {
        assertEquals(defaultDue, PregnancyDates.dueDateFromLastPeriod(lmp))
        assertEquals(lmp, PregnancyDates.lastPeriodFromDueDate(defaultDue))
    }

    @Test
    fun formatsGestationalWeekAndDay() {
        assertEquals(
            PregnancyDates.GestationalAge(0, 0),
            PregnancyDates.gestationalAge(defaultDue, lmp),
        )
        assertEquals(com.solene.app.text.text(com.solene.app.R.string.preg_week_day, 0, 0), PregnancyDates.gestationalAge(defaultDue, lmp)?.format())

        val midPregnancy = lmp.plusDays(14 * 7 + 3)
        val age = PregnancyDates.gestationalAge(defaultDue, midPregnancy)
        assertEquals(PregnancyDates.GestationalAge(14, 3), age)
        assertEquals(com.solene.app.text.text(com.solene.app.R.string.preg_week_day, 14, 3), age?.format())
        assertEquals(com.solene.app.text.text(com.solene.app.R.string.preg_week_short, 14), age?.weekLabel())
        assertNull(PregnancyDates.gestationalAge(defaultDue, lmp.minusDays(1)))
    }

    @Test
    fun dueDateOverrideShiftsGestationalAgeImmediately() {
        val adjustedDue = defaultDue.minusDays(7)
        val checkDate = lmp.plusDays(14 * 7) // Was Week 14, day 0 under defaultDue
        val age = PregnancyDates.gestationalAge(adjustedDue, checkDate)
        assertEquals(PregnancyDates.GestationalAge(15, 0), age)
        assertEquals(com.solene.app.text.text(com.solene.app.R.string.preg_week_day, 15, 0), age?.format())
    }

    @Test
    fun weekStartsInMonthRespectsOverrideEndDateAndHideFlag() {
        val active = PregnancyRecord(
            id = "1",
            lastPeriodDate = lmp.toString(),
            dueDate = defaultDue.toString(),
        )
        val mayStarts = PregnancyDates.weekStartsInMonth(
            records = listOf(active),
            year = 2026,
            month = 5,
            today = LocalDate.of(2026, 5, 20),
        )
        // 2026-02-01 + 13*7 = 2026-05-03 (W13), then May 10 (W14), May 17 (W15), May 24 (W16), May 31 (W17)
        assertEquals(
            mapOf(
                LocalDate.of(2026, 5, 3) to 13,
                LocalDate.of(2026, 5, 10) to 14,
                LocalDate.of(2026, 5, 17) to 15,
                LocalDate.of(2026, 5, 24) to 16,
                LocalDate.of(2026, 5, 31) to 17,
            ),
            mayStarts,
        )

        val endedVisible = active.copy(endedDate = "2026-05-12", hideAfterEnd = false)
        assertEquals(
            mapOf(
                LocalDate.of(2026, 5, 3) to 13,
                LocalDate.of(2026, 5, 10) to 14,
            ),
            PregnancyDates.weekStartsInMonth(listOf(endedVisible), 2026, 5, LocalDate.of(2026, 6, 1)),
        )

        val endedHidden = endedVisible.copy(hideAfterEnd = true)
        assertEquals(
            emptyMap<LocalDate, Int>(),
            PregnancyDates.weekStartsInMonth(listOf(endedHidden), 2026, 5, LocalDate.of(2026, 6, 1)),
        )
    }
}
