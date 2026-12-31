package com.solene.app.data.healthconnect

import com.solene.app.R
import com.solene.app.text.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

class WeightTrendTest {

    private val anchor = LocalDate.of(2026, 11, 30)

    private fun reading(date: LocalDate, kg: Double, hour: Int = 8): Pair<Instant, Double> =
        date.atTime(hour, 0).toInstant(ZoneOffset.UTC) to kg

    @Test
    fun emptyReadingsReturnsNull() {
        assertNull(buildWeightTrend(emptyList(), zone = ZoneOffset.UTC))
    }

    @Test
    fun singleReadingSetsLatestAndLeavesChangesNull() {
        val trend = buildWeightTrend(listOf(reading(anchor, 61.4)), zone = ZoneOffset.UTC)!!

        assertEquals(61.4, trend.latestKg, 0.001)
        assertEquals(anchor, trend.latestDate)
        assertNull(trend.change30DaysKg)
        assertNull(trend.change90DaysKg)
        assertNull(trend.changeSincePregnancyStartKg)
        assertEquals(12, trend.weeklyAveragesKg.size)
        assertEquals(List(11) { null } + listOf(61.4), trend.weeklyAveragesKg)
    }

    @Test
    fun keepsToTheSpanOnTheLabelAndPicksClosestToTarget() {
        val short30 = buildWeightTrend(
            listOf(reading(anchor.minusDays(24), 62.0), reading(anchor, 61.0)),
            zone = ZoneOffset.UTC,
        )!!
        assertNull(short30.change30DaysKg)
        assertNull(short30.change90DaysKg)

        val short90 = buildWeightTrend(
            listOf(reading(anchor.minusDays(79), 64.0), reading(anchor, 61.0)),
            zone = ZoneOffset.UTC,
        )!!
        assertNull(short90.change90DaysKg)

        val atCutoff = buildWeightTrend(
            listOf(
                reading(anchor.minusDays(80), 64.0),
                reading(anchor.minusDays(25), 62.0),
                reading(anchor, 61.0),
            ),
            zone = ZoneOffset.UTC,
        )!!
        assertEquals(-1.0, atCutoff.change30DaysKg!!, 0.001)
        assertEquals(-3.0, atCutoff.change90DaysKg!!, 0.001)

        // One reading from last year is no change "over 30 days" or "over 90 days".
        val tooOld = buildWeightTrend(
            listOf(reading(anchor.minusDays(300), 70.0), reading(anchor.minusDays(36), 62.0), reading(anchor, 61.0)),
            zone = ZoneOffset.UTC,
        )!!
        assertNull(tooOld.change30DaysKg)
        assertNull(tooOld.change90DaysKg)

        val picksClosest = buildWeightTrend(
            listOf(
                reading(anchor.minusDays(95), 65.0),
                reading(anchor.minusDays(88), 63.5),
                reading(anchor.minusDays(35), 62.5),
                reading(anchor.minusDays(28), 61.6),
                reading(anchor, 62.2),
            ),
            zone = ZoneOffset.UTC,
        )!!
        assertEquals(0.6, picksClosest.change30DaysKg!!, 0.001)
        assertEquals(-1.3, picksClosest.change90DaysKg!!, 0.001)
    }

    @Test
    fun weeklyAveragesAverageWithinWeeksAndKeepGapsAsNull() {
        // Unsorted inputs, multiple readings in latest week and week -2, gap in week -1, plus an 84-day-old reading.
        val trend = buildWeightTrend(
            listOf(
                reading(anchor.minusDays(84), 70.0), // outside 12-week (84-day) window
                reading(anchor.minusDays(83), 65.0), // week index 0
                reading(anchor.minusDays(14), 63.0), // week index 9
                reading(anchor.minusDays(16), 61.0), // week index 9
                reading(anchor, 60.0),               // week index 11
                reading(anchor.minusDays(3), 62.0),  // week index 11
            ),
            zone = ZoneOffset.UTC,
        )!!

        assertEquals(12, trend.weeklyAveragesKg.size)
        assertEquals(65.0, trend.weeklyAveragesKg[0]!!, 0.001)
        for (i in 1..8) assertNull(trend.weeklyAveragesKg[i])
        assertEquals(62.0, trend.weeklyAveragesKg[9]!!, 0.001)
        assertNull(trend.weeklyAveragesKg[10])
        assertEquals(61.0, trend.weeklyAveragesKg[11]!!, 0.001)
    }

    @Test
    fun pregnancyStartMatchesClosestWithin14Days() {
        val start = anchor.minusDays(120)

        val matchedBefore = buildWeightTrend(
            listOf(
                reading(start.minusDays(14), 58.0),
                reading(start.minusDays(20), 55.0),
                reading(anchor, 62.2),
            ),
            pregnancyStart = start,
            zone = ZoneOffset.UTC,
        )!!
        assertEquals(4.2, matchedBefore.changeSincePregnancyStartKg!!, 0.001)

        val picksClosest = buildWeightTrend(
            listOf(
                reading(start.minusDays(10), 57.0),
                reading(start.plusDays(3), 59.0),
                reading(anchor, 62.0),
            ),
            pregnancyStart = start,
            zone = ZoneOffset.UTC,
        )!!
        assertEquals(3.0, picksClosest.changeSincePregnancyStartKg!!, 0.001)

        val outsideWindow = buildWeightTrend(
            listOf(
                reading(start.minusDays(15), 58.0),
                reading(start.plusDays(15), 59.0),
                reading(anchor, 62.0),
            ),
            pregnancyStart = start,
            zone = ZoneOffset.UTC,
        )!!
        assertNull(outsideWindow.changeSincePregnancyStartKg)

        val singleOnStart = buildWeightTrend(
            listOf(reading(start, 58.0)),
            pregnancyStart = start,
            zone = ZoneOffset.UTC,
        )!!
        assertNull(singleOnStart.changeSincePregnancyStartKg)
    }

    @Test
    fun unitHelperUsesPoundsForUsLrMmAndKilogramsElsewhere() {
        fun localeFor(country: String) = Locale.Builder().setRegion(country).build()

        assertEquals(WeightUnit.LB, weightUnitForLocale(localeFor("US")))
        assertEquals(WeightUnit.LB, weightUnitForLocale(localeFor("LR")))
        assertEquals(WeightUnit.LB, weightUnitForLocale(localeFor("MM")))
        assertEquals(WeightUnit.KG, weightUnitForLocale(localeFor("GB")))
        assertEquals(WeightUnit.KG, weightUnitForLocale(localeFor("IN")))
        assertEquals(WeightUnit.KG, weightUnitForLocale(localeFor("DE")))
        assertEquals(WeightUnit.KG, weightUnitForLocale(Locale.ROOT))

        assertEquals(text(R.string.units_weight_kg, "61.4"), formatWeightValue(61.4, WeightUnit.KG, Locale.US))
        assertEquals(text(R.string.units_weight_lb, "135.4"), formatWeightValue(61.4, WeightUnit.LB, Locale.US))
        assertEquals(text(R.string.units_weight_kg, "+0.6"), formatWeightDelta(0.6, WeightUnit.KG, Locale.US))
        assertEquals(text(R.string.units_weight_kg, "-1.2"), formatWeightDelta(-1.2, WeightUnit.KG, Locale.US))
        assertEquals(text(R.string.units_weight_kg, "+0.0"), formatWeightDelta(-0.02, WeightUnit.KG, Locale.US))
    }
}
