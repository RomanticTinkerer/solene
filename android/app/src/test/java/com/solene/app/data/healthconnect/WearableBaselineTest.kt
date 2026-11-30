package com.solene.app.data.healthconnect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class WearableBaselineTest {

    private val start = LocalDate.of(2026, 11, 1)

    private fun day(offset: Int, bpm: Long?) = DailyWearableSummary(
        date = start.plusDays(offset.toLong()),
        restingHeartRateBpm = bpm,
        restingHeartRateAt = bpm?.let { Instant.parse("2026-11-01T07:00:00Z").plusSeconds(offset * 86_400L) },
    )

    @Test
    fun alignsByCycleDayAndKeepsGapsAsNull() {
        val history = listOf(day(0, 60), day(2, 61), day(3, 62), day(-1, 99))
        val trend = buildCycleTrend(history, start, start.plusDays(4), 28, TrendMetric.RESTING_HEART_RATE)!!
        assertEquals(listOf(60.0, null, 61.0, 62.0, null), trend.values)
        assertEquals(Instant.parse("2026-11-04T07:00:00Z"), trend.lastReadingAt)
    }

    @Test
    fun baselineIsFirstHalfMeanSkippingMissingDays() {
        // 10-day cycle: days 1..5 are the first half.
        val history = listOf(day(0, 60), day(1, null), day(2, 62), day(4, 64), day(5, 66), day(7, 67), day(9, 68))
        val trend = buildCycleTrend(history, start, start.plusDays(9), 10, TrendMetric.RESTING_HEART_RATE)!!
        assertEquals(62.0, trend.baseline!!, 0.001)
        assertEquals(5.0, trend.secondHalfDifference!!, 0.001)
    }

    @Test
    fun noSecondHalfDifferenceUntilEnoughReadings() {
        val history = listOf(day(0, 60), day(1, 61), day(2, 62), day(20, 70))
        val trend = buildCycleTrend(history, start, start.plusDays(20), 28, TrendMetric.RESTING_HEART_RATE)!!
        assertEquals(61.0, trend.baseline!!, 0.001)
        assertNull(trend.secondHalfDifference)
    }

    @Test
    fun tooFewReadingsOrOtherMetricGivesNull() {
        val history = listOf(day(0, 60), day(1, 61))
        assertNull(buildCycleTrend(history, start, start.plusDays(5), 28, TrendMetric.RESTING_HEART_RATE))
        val three = history + day(2, 62)
        assertNull(buildCycleTrend(three, start, start.plusDays(5), 28, TrendMetric.BASAL_TEMPERATURE))
        assertNull(buildCycleTrend(three, start, start.minusDays(1), 28, TrendMetric.RESTING_HEART_RATE))
    }
}
