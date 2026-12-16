package com.solene.app.widget

import com.solene.app.data.partner.PartnerSnapshot
import com.solene.app.data.pregnancy.PregnancyDates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

class CycleWidgetTextTest {

    private val sensitiveTerms = listOf("period", "cycle", "bleeding", "fertil")

    @Test
    fun discreetModeShowsNeutralTextEvenWithCycleData() {
        val text = buildCycleWidgetText(cycleDay = 14, daysUntilPeriod = 5, discreet = true)

        assertEquals("Solene", text.title)
        assertEquals("Tap to open", text.subtitle)
        val combined = "${text.title} ${text.subtitle}".lowercase()
        sensitiveTerms.forEach { term ->
            assertFalse("Unexpected sensitive term '$term' in '$combined'", term in combined)
        }
    }

    @Test
    fun noCycleDataShowsOpenSolenePrompt() {
        assertEquals(
            CycleWidgetText("Solene", "Open Solene to start"),
            buildCycleWidgetText(cycleDay = null, daysUntilPeriod = null, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Solene", "Open Solene to start"),
            buildCycleWidgetText(cycleDay = 0, daysUntilPeriod = 10, discreet = false),
        )
    }

    @Test
    fun nonDiscreetFormatsCycleDayAndPeriodEstimate() {
        assertEquals(
            CycleWidgetText("Day 12 of your cycle", "Period in 5 days"),
            buildCycleWidgetText(cycleDay = 12, daysUntilPeriod = 5, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Day 27 of your cycle", "Period tomorrow"),
            buildCycleWidgetText(cycleDay = 27, daysUntilPeriod = 1, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Day 28 of your cycle", "Period expected today"),
            buildCycleWidgetText(cycleDay = 28, daysUntilPeriod = 0, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Day 31 of your cycle", "Period may be late"),
            buildCycleWidgetText(cycleDay = 31, daysUntilPeriod = -3, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Day 4 of your cycle", "Tap to open"),
            buildCycleWidgetText(cycleDay = 4, daysUntilPeriod = null, discreet = false),
        )
    }

    @Test
    fun pregnancyShowsPregnancyModeUnlessDiscreet() {
        assertEquals(
            CycleWidgetText("Pregnancy mode", "Tap to open"),
            buildCycleWidgetText(cycleDay = null, daysUntilPeriod = null, discreet = false, pregnant = true),
        )
        assertEquals(
            CycleWidgetText("Solene", "Tap to open"),
            buildCycleWidgetText(cycleDay = null, daysUntilPeriod = null, discreet = true, pregnant = true),
        )
    }

    @Test
    fun pregnantNonDiscreetShowsWeekAndDaysToGo() {
        fun text(weeks: Int, day: Int, daysUntilDue: Int) = buildCycleWidgetText(
            cycleDay = null,
            daysUntilPeriod = null,
            discreet = false,
            pregnant = true,
            gestationalAge = PregnancyDates.GestationalAge(weeks, day),
            daysUntilDue = daysUntilDue,
        )

        assertEquals(CycleWidgetText("Week 20, day 3", "40 days to go"), text(20, 3, 40))
        assertEquals(CycleWidgetText("Week 39, day 6", "1 day to go"), text(39, 6, 1))
        assertEquals(CycleWidgetText("Week 40, day 0", "Due today"), text(40, 0, 0))
        assertEquals(CycleWidgetText("Week 40, day 1", "1 day past due"), text(40, 1, -1))
        assertEquals(CycleWidgetText("Week 41, day 2", "9 days past due"), text(41, 2, -9))
    }

    @Test
    fun pregnantDiscreetStaysNeutralEvenWithAge() {
        val text = buildCycleWidgetText(
            cycleDay = 12,
            daysUntilPeriod = 4,
            discreet = true,
            pregnant = true,
            gestationalAge = PregnancyDates.GestationalAge(20, 3),
            daysUntilDue = 40,
        )

        assertEquals(CycleWidgetText("Solene", "Tap to open"), text)
        val combined = "${text.title} ${text.subtitle}".lowercase()
        assertFalse("week" in combined)
        assertFalse("pregnan" in combined)
    }

    @Test
    fun negativeCycleDayAndTwoDaysOut() {
        assertEquals(
            CycleWidgetText("Solene", "Open Solene to start"),
            buildCycleWidgetText(cycleDay = -2, daysUntilPeriod = 3, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Day 26 of your cycle", "Period in 2 days"),
            buildCycleWidgetText(cycleDay = 26, daysUntilPeriod = 2, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Pregnancy mode", "Tap to open"),
            buildCycleWidgetText(cycleDay = 20, daysUntilPeriod = 1, discreet = false, pregnant = true),
        )
    }

    private fun at(text: String, zone: String) = ZonedDateTime.of(LocalDateTime.parse(text), ZoneId.of(zone))

    @Test
    fun widgetRefreshesOneMinuteAfterNextMidnight() {
        assertEquals(at("2026-12-03T00:01", "Europe/Berlin"), nextWidgetRefresh(at("2026-12-02T23:59:59", "Europe/Berlin")))
        // Right at midnight the new day is already showing, so the next refresh is a day away.
        assertEquals(at("2026-12-03T00:01", "Europe/Berlin"), nextWidgetRefresh(at("2026-12-02T00:00", "Europe/Berlin")))
        assertEquals(at("2027-01-01T00:01", "Asia/Kolkata"), nextWidgetRefresh(at("2026-12-31T12:00", "Asia/Kolkata")))
    }

    @Test
    fun widgetRefreshHandlesDaylightSavingDays() {
        // Spring forward at 02:00: the day is 23 hours long.
        val ny = nextWidgetRefresh(at("2026-03-08T00:00", "America/New_York"))
        assertEquals(at("2026-03-09T00:01", "America/New_York"), ny)
        assertEquals(Duration.ofHours(23).plusMinutes(1), Duration.between(at("2026-03-08T00:00", "America/New_York"), ny))
        // Fall back: the day is 25 hours long.
        val fall = nextWidgetRefresh(at("2026-11-01T00:00", "America/New_York"))
        assertEquals(Duration.ofHours(25).plusMinutes(1), Duration.between(at("2026-11-01T00:00", "America/New_York"), fall))
        // Havana skips midnight itself on 2026-03-08, so the day starts at 01:00.
        assertEquals(at("2026-03-08T01:01", "America/Havana"), nextWidgetRefresh(at("2026-03-07T23:59:59", "America/Havana")))
    }

    @Test
    fun partnerWidgetRespectsDiscreetAndMovesSnapshotForward() {
        val snapshot = PartnerSnapshot(at = "2026-12-01T10:00:00Z", day = 10, period = "2026-12-06")
        val today = LocalDate.of(2026, 12, 3)

        assertEquals(
            CycleWidgetText("Solene", "Tap to open"),
            buildPartnerWidgetText("Sam", snapshot, today, discreet = true),
        )
        assertEquals(
            CycleWidgetText("Solene", "Tap to open"),
            buildPartnerWidgetText("Sam", snapshot = null, today, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Sam · Day 12", "Period in 3 days"),
            buildPartnerWidgetText("Sam", snapshot, today, discreet = false),
        )
        val pregnant = PartnerSnapshot(at = "2026-12-01T10:00:00Z", day = 141, week = 20)
        assertEquals(
            CycleWidgetText("Your partner · Week 21", "Pregnancy"),
            buildPartnerWidgetText(null, pregnant, LocalDate.of(2026, 12, 8), discreet = false),
        )
    }

    @Test
    fun pregnancyWidgetCoversWeekZeroPastDueAndADueDateBeforeWeekZero() {
        val today = LocalDate.of(2026, 12, 16)
        fun textFor(due: String?): CycleWidgetText {
            val parsed = PregnancyDates.parseDate(due)
            return buildCycleWidgetText(
                cycleDay = 12,
                daysUntilPeriod = 4,
                discreet = false,
                pregnant = true,
                gestationalAge = parsed?.let { PregnancyDates.gestationalAge(it, today) },
                daysUntilDue = parsed?.let { ChronoUnit.DAYS.between(today, it).toInt() },
            )
        }

        assertEquals(CycleWidgetText("Week 0, day 0", "280 days to go"), textFor(today.plusDays(280).toString()))
        assertEquals(CycleWidgetText("Before week 0", "300 days to go"), textFor(today.plusDays(300).toString()))
        assertEquals(CycleWidgetText("Week 42, day 0", "14 days past due"), textFor(today.minusDays(14).toString()))
        assertEquals(CycleWidgetText("Week 42, day 3", "17 days past due"), textFor(today.minusDays(17).toString()))
        assertEquals(CycleWidgetText("Pregnancy mode", "Tap to open"), textFor("not-a-date"))
        assertEquals(CycleWidgetText("Pregnancy mode", "Tap to open"), textFor(null))
        assertEquals(
            CycleWidgetText("Week 40, day 1", "1 day past due"),
            textFor(today.minusDays(1).toString()),
        )
        assertEquals(
            CycleWidgetText("Solene", "Tap to open"),
            buildCycleWidgetText(
                cycleDay = 12,
                daysUntilPeriod = 4,
                discreet = true,
                pregnant = true,
                gestationalAge = null,
                daysUntilDue = 300,
            ),
        )
    }

    @Test
    fun partnerWidgetStalePregnancyBeatsCycleAndFutureShareDoesNotRollBackward() {
        val today = LocalDate.of(2026, 12, 16)
        val stalePregnancy = PartnerSnapshot(
            at = "2026-11-25T10:00:00Z",
            day = 200,
            week = 20,
            period = "2026-12-20",
        )
        assertEquals(
            CycleWidgetText("Sam · Week 23", "Pregnancy"),
            buildPartnerWidgetText("Sam", stalePregnancy, today, discreet = false),
        )
        assertEquals(
            CycleWidgetText("Solene", "Tap to open"),
            buildPartnerWidgetText("Sam", stalePregnancy, today, discreet = true),
        )

        val staleCycle = PartnerSnapshot(at = "2026-11-25T10:00:00Z", day = 10, period = "2026-12-20")
        assertEquals(
            CycleWidgetText("Sam · Day 31", "Period in 4 days"),
            buildPartnerWidgetText("Sam", staleCycle, today, discreet = false),
        )
        val late = PartnerSnapshot(at = "2026-11-25T10:00:00Z", day = 10, period = "2026-12-01")
        assertEquals(
            CycleWidgetText("Sam · Day 31", "Period may be late"),
            buildPartnerWidgetText("Sam", late, today, discreet = false),
        )

        val futurePregnancy = PartnerSnapshot(at = "2026-12-20T10:00:00Z", day = 210, week = 30, period = "2026-12-22")
        assertEquals(
            CycleWidgetText("Sam · Week 30", "Pregnancy"),
            buildPartnerWidgetText("Sam", futurePregnancy, today, discreet = false),
        )
        val futureCycle = PartnerSnapshot(at = "2026-12-20T10:00:00Z", day = 10, period = "nope")
        assertEquals(
            CycleWidgetText("Sam · Day 10", "Tap to open"),
            buildPartnerWidgetText("Sam", futureCycle, today, discreet = false),
        )
    }
}
