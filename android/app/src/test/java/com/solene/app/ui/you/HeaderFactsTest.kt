package com.solene.app.ui.you

import com.solene.app.R
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.text.text
import com.solene.app.ui.settings.UsualLengths
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class HeaderFactsTest {

    private val today = LocalDate.of(2026, 12, 25)
    private val typed = UsualLengths(cycle = 28, period = 5)
    private val logged = typed.copy(loggedCycle = 31.3, loggedPeriod = 3.7)

    private fun facts(
        lengths: UsualLengths,
        pregnancy: PregnancyRecord? = null,
        awaitingPeriod: Boolean = false,
    ) = headerFacts(pregnancy, today, awaitingPeriod, lengths)

    @Test
    fun loggedAveragesWinOverTypedNumbers() {
        assertEquals(
            listOf(text(R.string.you_cycle_pill, 31), text(R.string.you_period_pill, 4)),
            facts(logged),
        )
        assertEquals(listOf(text(R.string.you_cycle_pill, 28), text(R.string.you_period_pill, 5)), facts(typed))
        assertEquals(listOf(text(R.string.you_period_pill, 5)), facts(typed.copy(cycle = null)))
    }

    @Test
    fun pregnancyShowsTheWeekAndNothingAboutCyclesUntilAPeriodIsBack() {
        val pregnancy = PregnancyRecord(
            id = "1",
            lastPeriodDate = "2026-09-29",
            dueDate = "2027-07-06",
        )
        assertEquals(listOf(text(R.string.preg_week_day, 12, 3)), facts(logged, pregnancy = pregnancy))
        assertEquals(emptyList<Any>(), facts(logged, awaitingPeriod = true))
    }
}
