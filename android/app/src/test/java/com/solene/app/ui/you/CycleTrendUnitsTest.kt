package com.solene.app.ui.you

import com.solene.app.data.healthconnect.CycleTrend
import com.solene.app.data.healthconnect.TrendMetric
import com.solene.app.domain.model.TemperatureUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class CycleTrendUnitsTest {

    @Test
    fun skinTemperatureDeltaScalesByNineFifthsWithNoOffset() {
        val trend = CycleTrend(
            metric = TrendMetric.SKIN_TEMPERATURE,
            values = listOf(0.3, -0.2, null),
            baseline = 0.1,
            secondHalfDifference = 0.4,
            lastReadingAt = null,
        ).inTemperatureUnit(TemperatureUnit.FAHRENHEIT)

        assertEquals(0.54, trend.values[0]!!, 0.001)
        assertEquals(-0.36, trend.values[1]!!, 0.001)
        assertEquals(0.18, trend.baseline!!, 0.001)
        assertEquals(0.72, trend.secondHalfDifference!!, 0.001)
    }

    @Test
    fun basalDifferenceConvertsAsADeltaAndTheReadingDoesNot() {
        val trend = CycleTrend(
            metric = TrendMetric.BASAL_TEMPERATURE,
            values = listOf(36.5),
            baseline = 36.4,
            secondHalfDifference = 0.3,
            lastReadingAt = null,
        ).inTemperatureUnit(TemperatureUnit.FAHRENHEIT)

        assertEquals(97.7, trend.values[0]!!, 0.001)
        assertEquals(97.52, trend.baseline!!, 0.001)
        assertEquals(0.54, trend.secondHalfDifference!!, 0.001)
    }
}
