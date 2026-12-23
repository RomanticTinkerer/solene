package com.solene.app.data.insights

import com.solene.app.R
import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.domain.model.TrackingGoal
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CycleChangesTest {

    @Test
    fun regularCyclesShowNothing() {
        assertEquals(emptyList<String>(), cycleChangeNotices(listOf(28, 27, 29, 28, 30, 28), 5, 12))
        assertEquals(emptyList<String>(), cycleChangeNotices(emptyList(), null, null))
    }

    @Test
    fun lastCycleOutsideAdultRange() {
        assertEquals(
            listOf("Your last cycle was 41 days, longer than the usual 21 to 35."),
            cycleChangeNotices(listOf(28, 41), null, null),
        )
        assertEquals(
            listOf("Your last cycle was 19 days, shorter than the usual 21 to 35."),
            cycleChangeNotices(listOf(28, 19), null, null),
        )
    }

    @Test
    fun lastCycleFarFromOwnMedian() {
        assertEquals(
            listOf("Your last cycle was 9 days longer than your usual 24."),
            cycleChangeNotices(listOf(24, 24, 25, 24, 33), null, null),
        )
        // 7 days off is still within the usual swing.
        assertEquals(emptyList<String>(), cycleChangeNotices(listOf(30, 30, 30, 30, 23), null, null))
        // Needs at least 4 earlier cycles to know what is usual.
        assertEquals(emptyList<String>(), cycleChangeNotices(listOf(24, 24, 24, 33), null, null))
    }

    @Test
    fun largeSwingAcrossRecentCycles() {
        assertEquals(
            listOf("Your cycle length has varied by 12 days over your last 6 cycles."),
            cycleChangeNotices(listOf(50, 22, 34, 26, 30, 28, 27), null, null),
        )
        // A 9 day spread is not flagged.
        assertEquals(emptyList<String>(), cycleChangeNotices(listOf(24, 33, 28, 28), null, null))
    }

    @Test
    fun longPeriod() {
        assertEquals(
            listOf("Your last period lasted 9 days. Periods usually last up to 7."),
            cycleChangeNotices(listOf(28), 9, null),
        )
        assertEquals(emptyList<String>(), cycleChangeNotices(listOf(28), 7, null))
    }

    @Test
    fun boundaryValues() {
        fun notices(vararg lengths: Int, period: Int? = null) = cycleChangeNotices(lengths.toList(), period, null)

        // 21 and 35 are still in range, 20 and 36 are not
        assertEquals(emptyList<String>(), notices(28, 21))
        assertEquals(emptyList<String>(), notices(28, 35))
        assertEquals(1, notices(28, 20).size)
        assertEquals(1, notices(28, 36).size)
        // exactly 8 days off the median is flagged, 7 is not (covered above)
        assertEquals(listOf("Your last cycle was 8 days shorter than your usual 30."), notices(30, 30, 30, 30, 22))
        // a spread of exactly 10 is flagged, needs at least 4 cycles
        assertEquals(
            listOf("Your cycle length has varied by 10 days over your last 4 cycles."),
            notices(24, 34, 28, 28),
        )
        assertEquals(emptyList<String>(), notices(24, 34, 28))
        assertEquals(listOf("Your last period lasted 8 days. Periods usually last up to 7."), notices(period = 8))
    }

    @Test
    fun outOfRangeLastCycleSkipsTheMedianCheck() {
        // 40 is both out of range and 12 above the median: only the range notice shows, plus the spread
        assertEquals(
            listOf(
                "Your last cycle was 40 days, longer than the usual 21 to 35.",
                "Your cycle length has varied by 12 days over your last 5 cycles.",
            ),
            cycleChangeNotices(listOf(28, 28, 28, 28, 40), null, null),
        )
    }

    @Test
    fun noPeriodForNinetyDays() {
        assertEquals(
            listOf("It has been 90 days since your last period started."),
            cycleChangeNotices(emptyList(), null, 90),
        )
        assertEquals(emptyList<String>(), cycleChangeNotices(emptyList(), null, 89))
    }

    @Test
    fun perimenopauseSkipsIrregularCycleNoticesButKeepsLongPeriod() {
        val peri = TrackingGoal.PERIMENOPAUSE
        assertEquals(emptyList<String>(), cycleChangeNotices(listOf(50, 22, 34, 26, 30, 90), null, 200, peri))
        assertEquals(
            listOf("Your last period lasted 9 days. Periods usually last up to 7."),
            cycleChangeNotices(listOf(28, 70), 9, null, peri),
        )
        // other goals keep the default notices
        assertEquals(
            cycleChangeNotices(listOf(28, 41), 9, 90),
            cycleChangeNotices(listOf(28, 41), 9, 90, TrackingGoal.TRYING_TO_CONCEIVE),
        )
    }

    @Test
    fun hormonalMethodKeepsOnlyTheLongPeriodNotice() {
        for (goal in listOf(TrackingGoal.CYCLE, TrackingGoal.PERIMENOPAUSE)) {
            val notices = cycleChangeNotices(
                cycleLengths = listOf(50, 22, 34, 26, 30, 90),
                lastPeriodLength = 9,
                daysSinceLastStart = 200,
                goal = goal,
                bleedingDates = listOf(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 3, 1)),
                onHormonalBirthControl = true,
            )
            assertEquals(listOf(R.string.insight_period_long), notices.map { it.id })
        }
    }

    @Test
    fun aGapWithAPregnancyInItIsNotBleedingAfterMenopause() {
        val dates = listOf(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 3, 1))
        fun notices(record: PregnancyRecord) = cycleChangeNotices(
            emptyList(), null, null, TrackingGoal.PERIMENOPAUSE, dates, pregnancies = listOf(record),
        ).map { it.id }

        // The last period was counted back from a scan and is a few days before the logged one.
        val inside = PregnancyRecord("p", "2024-12-28", "2025-10-04", endedDate = "2025-10-01")
        assertEquals(emptyList<Int>(), notices(inside))
        val before = PregnancyRecord("p", "2023-01-01", "2023-10-08", endedDate = "2023-10-01")
        assertEquals(listOf(R.string.insight_bleeding_after_year), notices(before))
    }

    @Test
    fun bleedingAfterAYearOnlyFlaggedInPerimenopauseMode() {
        val notice = "You logged bleeding after a year without periods. Please see a doctor about this."
        val start = LocalDate.of(2025, 1, 1)
        val afterGap = start.plusDays(366)
        fun notices(dates: List<LocalDate>, goal: TrackingGoal = TrackingGoal.PERIMENOPAUSE) =
            cycleChangeNotices(emptyList(), null, null, goal, dates)

        assertEquals(listOf(notice), notices(listOf(start.minusDays(1), start, afterGap)))
        assertEquals(listOf(notice), notices(listOf(start, afterGap, afterGap.plusDays(40), afterGap.plusDays(365))))
        assertEquals(emptyList<String>(), notices(listOf(start, start.plusDays(365))))
        assertEquals(emptyList<String>(), notices(listOf(afterGap)))
        // an old gap, followed by over a year of bleeding, is not flagged
        assertEquals(emptyList<String>(), notices(listOf(start, afterGap, afterGap.plusDays(40), afterGap.plusDays(366))))
        assertEquals(emptyList<String>(), notices(listOf(start, afterGap), TrackingGoal.CYCLE))
    }
}
