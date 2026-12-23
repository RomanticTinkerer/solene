package com.solene.app.widget

import com.solene.app.R
import com.solene.app.data.partner.PartnerSnapshot
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.text.plural
import com.solene.app.text.text as str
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
            CycleWidgetText(str(R.string.app_name), str(R.string.widget_open_to_start)),
            buildCycleWidgetText(cycleDay = null, daysUntilPeriod = null, discreet = false),
        )
        assertEquals(
            CycleWidgetText(str(R.string.app_name), str(R.string.widget_open_to_start)),
            buildCycleWidgetText(cycleDay = 0, daysUntilPeriod = 10, discreet = false),
        )
    }

    @Test
    fun nonDiscreetFormatsCycleDayAndPeriodEstimate() {
        assertEquals(
            CycleWidgetText(str(R.string.widget_day_of_cycle, 12), plural(R.plurals.widget_period_in_days, 5, 5)),
            buildCycleWidgetText(cycleDay = 12, daysUntilPeriod = 5, discreet = false),
        )
        assertEquals(
            CycleWidgetText(str(R.string.widget_day_of_cycle, 27), str(R.string.widget_period_tomorrow)),
            buildCycleWidgetText(cycleDay = 27, daysUntilPeriod = 1, discreet = false),
        )
        assertEquals(
            CycleWidgetText(str(R.string.widget_day_of_cycle, 28), str(R.string.widget_period_today)),
            buildCycleWidgetText(cycleDay = 28, daysUntilPeriod = 0, discreet = false),
        )
        assertEquals(
            CycleWidgetText(str(R.string.widget_day_of_cycle, 31), str(R.string.widget_period_late)),
            buildCycleWidgetText(cycleDay = 31, daysUntilPeriod = -3, discreet = false),
        )
        assertEquals(
            CycleWidgetText(str(R.string.widget_day_of_cycle, 4), str(R.string.widget_tap_to_open)),
            buildCycleWidgetText(cycleDay = 4, daysUntilPeriod = null, discreet = false),
        )
    }

    @Test
    fun pregnancyShowsPregnancyModeUnlessDiscreet() {
        assertEquals(
            CycleWidgetText(str(R.string.widget_pregnancy_mode), str(R.string.widget_tap_to_open)),
            buildCycleWidgetText(cycleDay = null, daysUntilPeriod = null, discreet = false, pregnant = true),
        )
        assertEquals(
            CycleWidgetText(str(R.string.app_name), str(R.string.widget_tap_to_open)),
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

        assertEquals(CycleWidgetText(str(R.string.preg_week_day, 20, 3), plural(R.plurals.widget_days_to_go, 40, 40)), text(20, 3, 40))
        assertEquals(CycleWidgetText(str(R.string.preg_week_day, 39, 6), plural(R.plurals.widget_days_to_go, 1, 1)), text(39, 6, 1))
        assertEquals(CycleWidgetText(str(R.string.preg_week_day, 40, 0), str(R.string.widget_due_today)), text(40, 0, 0))
        assertEquals(CycleWidgetText(str(R.string.preg_week_day, 40, 1), plural(R.plurals.widget_days_past_due, 1, 1)), text(40, 1, -1))
        assertEquals(CycleWidgetText(str(R.string.preg_week_day, 41, 2), plural(R.plurals.widget_days_past_due, 9, 9)), text(41, 2, -9))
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

        assertEquals(CycleWidgetText(str(R.string.app_name), str(R.string.widget_tap_to_open)), text)
        val combined = "${text.title} ${text.subtitle}".lowercase()
        assertFalse("week" in combined)
        assertFalse("pregnan" in combined)
    }

    @Test
    fun negativeCycleDayAndTwoDaysOut() {
        assertEquals(
            CycleWidgetText(str(R.string.app_name), str(R.string.widget_open_to_start)),
            buildCycleWidgetText(cycleDay = -2, daysUntilPeriod = 3, discreet = false),
        )
        assertEquals(
            CycleWidgetText(str(R.string.widget_day_of_cycle, 26), plural(R.plurals.widget_period_in_days, 2, 2)),
            buildCycleWidgetText(cycleDay = 26, daysUntilPeriod = 2, discreet = false),
        )
        assertEquals(
            CycleWidgetText(str(R.string.widget_pregnancy_mode), str(R.string.widget_tap_to_open)),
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
            CycleWidgetText(str(R.string.app_name), str(R.string.widget_tap_to_open)),
            buildPartnerWidgetText("Sam", snapshot, today, discreet = true),
        )
        assertEquals(
            CycleWidgetText(str(R.string.app_name), str(R.string.widget_tap_to_open)),
            buildPartnerWidgetText("Sam", snapshot = null, today, discreet = false),
        )
        assertEquals(
            CycleWidgetText(str(R.string.widget_partner_day, "Sam", 12), plural(R.plurals.widget_period_in_days, 3, 3)),
            buildPartnerWidgetText("Sam", snapshot, today, discreet = false),
        )
        val pregnant = PartnerSnapshot(at = "2026-12-01T10:00:00Z", day = 141, week = 20)
        assertEquals(
            CycleWidgetText(str(R.string.widget_partner_week, str(R.string.widget_your_partner), 21), str(R.string.widget_pregnancy)),
            buildPartnerWidgetText(null, pregnant, LocalDate.of(2026, 12, 8), discreet = false),
        )
        assertEquals(
            CycleWidgetText(str(R.string.app_name), str(R.string.partner_nothing_now)),
            buildPartnerWidgetText("Sam", PartnerSnapshot(at = "2026-12-01T10:00:00Z", day = 0), LocalDate.of(2026, 12, 8), discreet = false),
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

        assertEquals(CycleWidgetText(str(R.string.preg_week_day, 0, 0), plural(R.plurals.widget_days_to_go, 280, 280)), textFor(today.plusDays(280).toString()))
        assertEquals(CycleWidgetText(str(R.string.widget_before_week_0), plural(R.plurals.widget_days_to_go, 300, 300)), textFor(today.plusDays(300).toString()))
        assertEquals(CycleWidgetText(str(R.string.preg_week_day, 42, 0), plural(R.plurals.widget_days_past_due, 14, 14)), textFor(today.minusDays(14).toString()))
        assertEquals(CycleWidgetText(str(R.string.preg_week_day, 42, 3), plural(R.plurals.widget_days_past_due, 17, 17)), textFor(today.minusDays(17).toString()))
        assertEquals(CycleWidgetText(str(R.string.widget_pregnancy_mode), str(R.string.widget_tap_to_open)), textFor("not-a-date"))
        assertEquals(CycleWidgetText(str(R.string.widget_pregnancy_mode), str(R.string.widget_tap_to_open)), textFor(null))
        assertEquals(
            CycleWidgetText(str(R.string.preg_week_day, 40, 1), plural(R.plurals.widget_days_past_due, 1, 1)),
            textFor(today.minusDays(1).toString()),
        )
        assertEquals(
            CycleWidgetText(str(R.string.app_name), str(R.string.widget_tap_to_open)),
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
            CycleWidgetText(str(R.string.widget_partner_week, "Sam", 23), str(R.string.widget_pregnancy)),
            buildPartnerWidgetText("Sam", stalePregnancy, today, discreet = false),
        )
        assertEquals(
            CycleWidgetText(str(R.string.app_name), str(R.string.widget_tap_to_open)),
            buildPartnerWidgetText("Sam", stalePregnancy, today, discreet = true),
        )

        val staleCycle = PartnerSnapshot(at = "2026-11-25T10:00:00Z", day = 10, period = "2026-12-20")
        assertEquals(
            CycleWidgetText(str(R.string.widget_partner_day, "Sam", 31), plural(R.plurals.widget_period_in_days, 4, 4)),
            buildPartnerWidgetText("Sam", staleCycle, today, discreet = false),
        )
        val late = PartnerSnapshot(at = "2026-11-25T10:00:00Z", day = 10, period = "2026-12-01")
        assertEquals(
            CycleWidgetText(str(R.string.widget_partner_day, "Sam", 31), str(R.string.widget_period_late)),
            buildPartnerWidgetText("Sam", late, today, discreet = false),
        )

        val futurePregnancy = PartnerSnapshot(at = "2026-12-20T10:00:00Z", day = 210, week = 30, period = "2026-12-22")
        assertEquals(
            CycleWidgetText(str(R.string.widget_partner_week, "Sam", 30), str(R.string.widget_pregnancy)),
            buildPartnerWidgetText("Sam", futurePregnancy, today, discreet = false),
        )
        val futureCycle = PartnerSnapshot(at = "2026-12-20T10:00:00Z", day = 10, period = "nope")
        assertEquals(
            CycleWidgetText(str(R.string.widget_partner_day, "Sam", 10), str(R.string.widget_tap_to_open)),
            buildPartnerWidgetText("Sam", futureCycle, today, discreet = false),
        )
    }
}
