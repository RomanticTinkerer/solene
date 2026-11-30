package com.solene.app.data.healthconnect

import androidx.health.connect.client.records.MenstruationFlowRecord
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Mood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class MenstruationImportTest {

    @Test
    fun mapsAllFlowLevelsToBleedingIntensity() {
        assertEquals(BleedingIntensity.LIGHT, mapMenstruationFlow(MenstruationFlowRecord.FLOW_LIGHT))
        assertEquals(BleedingIntensity.MEDIUM, mapMenstruationFlow(MenstruationFlowRecord.FLOW_MEDIUM))
        assertEquals(BleedingIntensity.HEAVY, mapMenstruationFlow(MenstruationFlowRecord.FLOW_HEAVY))
        assertEquals(BleedingIntensity.MEDIUM, mapMenstruationFlow(MenstruationFlowRecord.FLOW_UNKNOWN))
        assertEquals(BleedingIntensity.MEDIUM, mapMenstruationFlow(99))
    }

    @Test
    fun usesPeriodRecordFallbackOnlyWhenFlowIsMissingAndHonorsExclusiveMidnight() {
        val flows = listOf(
            MenstruationFlowSample(
                time = Instant.parse("2026-10-01T09:00:00Z"),
                zoneOffset = ZoneOffset.UTC,
                flow = MenstruationFlowRecord.FLOW_HEAVY,
            ),
            MenstruationFlowSample(
                time = Instant.parse("2026-10-02T08:00:00Z"),
                zoneOffset = ZoneOffset.UTC,
                flow = MenstruationFlowRecord.FLOW_LIGHT,
            ),
        )
        // Exclusive midnight end (Oct 5 00:00Z) spans Oct 1..Oct 4.
        val periods = listOf(
            MenstruationPeriodSample(
                startTime = Instant.parse("2026-10-01T00:00:00Z"),
                startZoneOffset = ZoneOffset.UTC,
                endTime = Instant.parse("2026-10-05T00:00:00Z"),
                endZoneOffset = ZoneOffset.UTC,
            ),
        )

        val preview = planMenstruationImport(
            flowRecords = flows,
            periodRecords = periods,
            existingDays = emptyList(),
            fallbackZone = ZoneOffset.UTC,
        )

        assertEquals(4, preview.totalFoundCount)
        assertEquals(1, preview.periodCount)
        assertEquals(0, preview.skippedCount)
        assertEquals(LocalDate.of(2026, 10, 1), preview.earliestDate)
        assertEquals(LocalDate.of(2026, 10, 4), preview.latestDate)
        assertEquals(
            listOf(
                CycleDay(date = LocalDate.of(2026, 10, 1), bleeding = BleedingIntensity.HEAVY),
                CycleDay(date = LocalDate.of(2026, 10, 2), bleeding = BleedingIntensity.LIGHT),
                CycleDay(date = LocalDate.of(2026, 10, 3), bleeding = BleedingIntensity.MEDIUM),
                CycleDay(date = LocalDate.of(2026, 10, 4), bleeding = BleedingIntensity.MEDIUM),
            ),
            preview.daysToImport,
        )
    }

    @Test
    fun skipsAlreadyLoggedDatesWithoutOverwritingBleedingOrOtherSymptoms() {
        val plusFiveThirty = ZoneOffset.ofHoursMinutes(5, 30)
        // 2026-10-10T20:00Z is 2026-10-11 01:30+05:30.
        val flows = listOf(
            MenstruationFlowSample(
                time = Instant.parse("2026-10-10T10:00:00Z"),
                zoneOffset = ZoneOffset.UTC,
                flow = MenstruationFlowRecord.FLOW_HEAVY,
            ),
            MenstruationFlowSample(
                time = Instant.parse("2026-10-10T20:00:00Z"),
                zoneOffset = plusFiveThirty,
                flow = MenstruationFlowRecord.FLOW_LIGHT,
            ),
            MenstruationFlowSample(
                time = Instant.parse("2026-11-08T08:00:00Z"),
                zoneOffset = ZoneOffset.UTC,
                flow = MenstruationFlowRecord.FLOW_MEDIUM,
            ),
            MenstruationFlowSample(
                time = Instant.parse("2026-11-09T08:00:00Z"),
                zoneOffset = ZoneOffset.UTC,
                flow = MenstruationFlowRecord.FLOW_HEAVY,
            ),
        )
        val existing = listOf(
            CycleDay(date = LocalDate.of(2026, 10, 10), bleeding = BleedingIntensity.SPOTTING),
            CycleDay(date = LocalDate.of(2026, 11, 8), moods = listOf(Mood.CALM), temperature = 36.4),
        )

        val preview = planMenstruationImport(
            flowRecords = flows,
            periodRecords = emptyList(),
            existingDays = existing,
            fallbackZone = ZoneOffset.UTC,
        )

        assertEquals(4, preview.totalFoundCount)
        assertEquals(2, preview.periodCount)
        assertEquals(2, preview.skippedCount)
        assertEquals(
            listOf(
                CycleDay(date = LocalDate.of(2026, 10, 11), bleeding = BleedingIntensity.LIGHT),
                CycleDay(date = LocalDate.of(2026, 11, 9), bleeding = BleedingIntensity.HEAVY),
            ),
            preview.daysToImport,
        )

        val summary = formatMenstruationImportSummary(preview, DateTimeFormatter.ISO_LOCAL_DATE)
        assertTrue(summary.contains("2 bleeding days"))
        assertTrue(summary.contains("2 periods"))
        assertTrue(summary.contains("2026-10-10 to 2026-11-09"))
        assertTrue(summary.contains("2 already-logged days will be skipped"))
    }

    @Test
    fun prefersSpecificFlowOverUnknownOnSameDayAndHandlesEmptyInput() {
        val flows = listOf(
            MenstruationFlowSample(Instant.parse("2026-10-05T12:00:00Z"), ZoneOffset.UTC, MenstruationFlowRecord.FLOW_UNKNOWN),
            MenstruationFlowSample(Instant.parse("2026-10-05T08:00:00Z"), ZoneOffset.UTC, MenstruationFlowRecord.FLOW_LIGHT),
        )
        val preview = planMenstruationImport(flows, emptyList(), emptyList(), ZoneOffset.UTC)
        assertEquals(listOf(CycleDay(LocalDate.of(2026, 10, 5), bleeding = BleedingIntensity.LIGHT)), preview.daysToImport)

        val empty = planMenstruationImport(emptyList(), emptyList(), emptyList(), ZoneOffset.UTC)
        assertEquals(0, empty.totalFoundCount)
        assertEquals(0, empty.periodCount)
        assertNull(empty.earliestDate)
    }
}
