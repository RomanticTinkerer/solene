package com.solene.app.data.healthconnect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class WearableHistoryMapperTest {

    @Test
    fun keepsMissingDaysAsNullWithoutZeroFilling() {
        val endDate = LocalDate.of(2026, 10, 10)
        val history = buildDailyWearableHistory(
            days = 3,
            endDate = endDate,
            stepsByDate = mapOf(LocalDate.of(2026, 10, 8) to 6400L),
            fallbackZone = ZoneOffset.UTC,
        )

        assertEquals(3, history.size)
        assertEquals(LocalDate.of(2026, 10, 8), history[0].date)
        assertEquals(6400L, history[0].steps)
        assertNull(history[0].restingHeartRateBpm)

        assertEquals(LocalDate.of(2026, 10, 9), history[1].date)
        assertNull(history[1].steps)
        assertNull(history[1].sleepMinutes)
        assertNull(history[1].basalTemperatureCelsius)

        assertEquals(LocalDate.of(2026, 10, 10), history[2].date)
        assertNull(history[2].steps)
    }

    @Test
    fun assignsOvernightSleepAndSkinTempToWakeUpDateInRecordOffset() {
        // Sleep crosses midnight in +02:00: 2026-10-09 23:30+02:00 -> 2026-10-10 06:45+02:00.
        val sleepStart = Instant.parse("2026-10-09T21:30:00Z")
        val sleepEnd = Instant.parse("2026-10-10T04:45:00Z")
        val plusTwo = ZoneOffset.ofHours(2)

        // Travel case: 2026-10-10T03:00Z is 2026-10-09 22:00 in -05:00, even when system zone is +05:30.
        val travelTime = Instant.parse("2026-10-10T03:00:00Z")
        val minusFive = ZoneOffset.ofHours(-5)

        val history = buildDailyWearableHistory(
            days = 2,
            endDate = LocalDate.of(2026, 10, 10),
            sleepSessions = listOf(
                IntervalVitalSample(
                    startTime = sleepStart,
                    startZoneOffset = plusTwo,
                    endTime = sleepEnd,
                    endZoneOffset = plusTwo,
                    value = 435L,
                    sourceApp = "watch.app",
                ),
            ),
            skinTemperatureDelta = listOf(
                IntervalVitalSample(
                    startTime = sleepStart,
                    startZoneOffset = plusTwo,
                    endTime = sleepEnd,
                    endZoneOffset = plusTwo,
                    value = -0.25,
                    sourceApp = "watch.app",
                ),
            ),
            restingHeartRate = listOf(
                InstantVitalSample(travelTime, minusFive, 58L, "watch.app"),
            ),
            fallbackZone = ZoneId.of("Asia/Kolkata"),
        )

        val oct9 = history[0]
        val oct10 = history[1]

        assertEquals(58L, oct9.restingHeartRateBpm)
        assertNull(oct9.sleepMinutes)
        assertNull(oct9.skinTemperatureDeltaCelsius)

        assertEquals(435L, oct10.sleepMinutes)
        assertEquals(-0.25, oct10.skinTemperatureDeltaCelsius!!, 0.001)
        assertNull(oct10.restingHeartRateBpm)
    }

    @Test
    fun deduplicatesOverlappingSleepSourcesOnSameWakeUpDate() {
        val endDate = LocalDate.of(2026, 10, 10)
        val history = buildDailyWearableHistory(
            days = 1,
            endDate = endDate,
            sleepSessions = listOf(
                IntervalVitalSample(
                    startTime = Instant.parse("2026-10-09T23:00:00Z"),
                    startZoneOffset = ZoneOffset.UTC,
                    endTime = Instant.parse("2026-10-10T06:00:00Z"),
                    endZoneOffset = ZoneOffset.UTC,
                    value = 420L,
                    sourceApp = "phone.app",
                ),
                IntervalVitalSample(
                    startTime = Instant.parse("2026-10-09T23:10:00Z"),
                    startZoneOffset = ZoneOffset.UTC,
                    endTime = Instant.parse("2026-10-10T06:15:00Z"),
                    endZoneOffset = ZoneOffset.UTC,
                    value = 425L,
                    sourceApp = "watch.app",
                ),
            ),
            fallbackZone = ZoneOffset.UTC,
        )

        assertEquals(425L, history.single().sleepMinutes)
    }
}
