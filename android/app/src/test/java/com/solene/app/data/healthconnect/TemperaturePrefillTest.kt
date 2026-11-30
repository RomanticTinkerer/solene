package com.solene.app.data.healthconnect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class TemperaturePrefillTest {

    private val targetDate = LocalDate.of(2026, 10, 10)

    @Test
    fun loggedTemperatureWinsOverHealthConnectPrefill() {
        val sample = InstantVitalSample(
            time = Instant.parse("2026-10-10T06:30:00Z"),
            zoneOffset = ZoneOffset.UTC,
            value = 36.45,
            sourceApp = "ring.app",
        )

        val prefill = resolveTemperaturePrefill(
            loggedTemperature = 36.6,
            basalRecords = listOf(sample),
            targetDate = targetDate,
            fallbackZone = ZoneOffset.UTC,
        )

        assertNull(prefill)
    }

    @Test
    fun ignoresOutOfRangeAndOtherDayReadings() {
        val samples = listOf(
            InstantVitalSample(Instant.parse("2026-10-10T06:00:00Z"), ZoneOffset.UTC, 34.9, "bad.low"),
            InstantVitalSample(Instant.parse("2026-10-10T06:10:00Z"), ZoneOffset.UTC, 42.1, "bad.high"),
            InstantVitalSample(Instant.parse("2026-10-09T23:00:00Z"), ZoneOffset.UTC, 36.4, "prev.day"),
            InstantVitalSample(Instant.parse("2026-10-10T06:30:00Z"), ZoneOffset.UTC, 36.524, "ring.app"),
        )

        val prefill = resolveTemperaturePrefill(
            loggedTemperature = null,
            basalRecords = samples,
            targetDate = targetDate,
            fallbackZone = ZoneOffset.UTC,
        )

        assertNotNull(prefill)
        assertEquals(36.52, prefill!!.celsius, 0.0)
        assertEquals("ring.app", prefill.sourceApp)
    }

    @Test
    fun returnsNullWhenOnlyOutOfRangeReadingsExist() {
        val samples = listOf(
            InstantVitalSample(Instant.parse("2026-10-10T06:00:00Z"), ZoneOffset.UTC, 34.5, "sensor"),
            InstantVitalSample(Instant.parse("2026-10-10T06:05:00Z"), ZoneOffset.UTC, Double.NaN, "sensor"),
        )

        val prefill = resolveTemperaturePrefill(
            loggedTemperature = null,
            basalRecords = samples,
            targetDate = targetDate,
            fallbackZone = ZoneOffset.UTC,
        )

        assertNull(prefill)
    }
}
