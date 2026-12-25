package com.solene.app.notifications

import com.solene.app.data.datastore.UserProfile
import com.solene.app.data.partner.PartnerRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderScheduleTest {

    private val zone = ZoneId.of("Asia/Kolkata")
    private val eight = LocalTime.of(8, 0)

    private fun at(text: String, zone: ZoneId = this.zone) = ZonedDateTime.of(LocalDateTime.parse(text), zone)

    @Test
    fun dailyReminderFiresLaterTodayWhenTheTimeIsAhead() {
        assertEquals(at("2026-10-07T08:00"), ReminderSchedule.nextDaily(at("2026-10-07T06:30"), eight))
    }

    @Test
    fun dailyReminderMovesToTomorrowOnceTheTimeHasCome() {
        assertEquals(at("2026-10-08T08:00"), ReminderSchedule.nextDaily(at("2026-10-07T08:00"), eight))
        assertEquals(at("2026-10-08T08:00"), ReminderSchedule.nextDaily(at("2026-10-07T21:00"), eight))
    }

    @Test
    fun pausedRemindersComeBackOnTheDayThePauseEnds() {
        val now = at("2026-12-23T07:00")
        val from = ReminderSchedule.planFrom(now, LocalDate.of(2026, 12, 26))
        assertEquals(at("2026-12-26T08:00"), ReminderSchedule.nextDaily(from, eight))
        assertEquals(at("2026-12-26T00:00"), ReminderSchedule.nextDaily(from, LocalTime.MIDNIGHT))
        assertNull(ReminderSchedule.periodReminder(from, LocalDate.of(2026, 12, 28), eight, 3))
        assertEquals(at("2026-12-26T08:00"), ReminderSchedule.periodReminder(from, LocalDate.of(2026, 12, 29), eight, 3))
        assertEquals(now, ReminderSchedule.planFrom(now, null))
    }

    @Test
    fun lateTemperatureReminderOnlyHelpsForAnHour() {
        val planned = at("2026-10-07T07:00")
        val action = ReminderScheduler.ACTION_TEMPERATURE
        assertEquals(planned, ReminderSchedule.late(action, planned, at("2026-10-07T07:00")))
        assertEquals(planned, ReminderSchedule.late(action, planned, at("2026-10-07T08:00")))
        assertNull(ReminderSchedule.late(action, planned, at("2026-10-07T08:01")))
    }

    @Test
    fun lateBirthControlReminderHelpsForADayAndOtherMethodsForAWeek() {
        val planned = at("2026-10-07T21:00")
        listOf(ReminderScheduler.ACTION_PILL, ReminderScheduler.ACTION_METHOD).forEach { action ->
            assertEquals(planned, ReminderSchedule.late(action, planned, at("2026-10-07T21:04")))
            assertEquals(planned, ReminderSchedule.late(action, planned, at("2026-10-08T20:59")))
        }
        assertEquals(planned, ReminderSchedule.late(ReminderScheduler.ACTION_METHOD, planned, at("2026-10-14T21:00")))
        assertNull(ReminderSchedule.late(ReminderScheduler.ACTION_METHOD, planned, at("2026-10-14T21:01")))
    }

    @Test
    fun flyingEastKeepsTonightsPill() {
        val berlin = ZoneId.of("Europe/Berlin")
        val tokyo = ZoneId.of("Asia/Tokyo")
        val tonight = at("2026-10-07T21:00", berlin)
        val landed = at("2026-10-07T22:00", tokyo)
        val tomorrow = ReminderSchedule.nextDaily(landed, LocalTime.of(21, 0))
        assertEquals(tonight, ReminderSchedule.afterFlight(tonight, tomorrow, landed))
        assertEquals(tonight, ReminderSchedule.afterFlight(tonight, null, landed))
        // Rung already, or made in the zone she's in: the new plan counts.
        assertEquals(tomorrow, ReminderSchedule.afterFlight(at("2026-10-06T21:00", berlin), tomorrow, landed))
        assertEquals(tomorrow, ReminderSchedule.afterFlight(at("2026-10-07T23:00", tokyo), tomorrow, landed))
        assertNull(ReminderSchedule.afterFlight(at("2026-10-07T23:00", tokyo), null, landed))
        // It rings at 4 in the morning there, still about the day it was planned for.
        assertEquals(tonight, ReminderSchedule.late(ReminderScheduler.ACTION_PERIOD, tonight, at("2026-10-08T04:01", tokyo)))
    }

    @Test
    fun otherLateRemindersOnlyHelpOnTheSameDay() {
        val planned = at("2026-10-07T19:00")
        listOf(
            ReminderScheduler.ACTION_DAILY,
            ReminderScheduler.ACTION_PERIOD,
            ReminderScheduler.ACTION_WELLBEING,
            ReminderScheduler.ACTION_PARTNER_HEADS_UP,
        ).forEach { action ->
            assertEquals(planned, ReminderSchedule.late(action, planned, at("2026-10-07T23:59")))
            assertNull(ReminderSchedule.late(action, planned, at("2026-10-08T00:01")))
        }
    }

    @Test
    fun afterDaysWithThePhoneOffDailyRemindersAreAboutTheNewestMissedDay() {
        val now = at("2026-10-10T09:30")
        assertEquals(
            at("2026-10-10T08:00"),
            ReminderSchedule.late(ReminderScheduler.ACTION_DAILY, at("2026-10-07T08:00"), now),
        )
        assertEquals(
            at("2026-10-09T21:00"),
            ReminderSchedule.late(ReminderScheduler.ACTION_PILL, at("2026-10-07T21:00"), now),
        )
        assertEquals(
            at("2026-10-07T21:00"),
            ReminderSchedule.late(ReminderScheduler.ACTION_METHOD, at("2026-10-07T21:00"), now),
        )
        assertNull(ReminderSchedule.late(ReminderScheduler.ACTION_PERIOD, at("2026-10-07T08:00"), now))
    }

    @Test
    fun dailyReminderAcrossMidnightSchedulesNextEarlyMorning() {
        val fivePastMidnight = LocalTime.of(0, 5)
        assertEquals(
            at("2026-10-08T00:05"),
            ReminderSchedule.nextDaily(at("2026-10-07T23:59"), fivePastMidnight),
        )
        assertEquals(
            at("2026-10-08T00:05"),
            ReminderSchedule.nextDaily(at("2026-10-08T00:04"), fivePastMidnight),
        )
        assertEquals(
            at("2026-10-08T23:59"),
            ReminderSchedule.nextDaily(at("2026-10-07T23:59:59"), LocalTime.of(23, 59)),
        )
    }

    @Test
    fun dailyReminderAcrossSpringForwardDstInBerlin() {
        val berlin = ZoneId.of("Europe/Berlin")
        // Last Sunday of March 2026 is 2026-03-29 (02:00 CET -> 03:00 CEST).
        val gap = ReminderSchedule.nextDaily(at("2026-03-28T23:00", berlin), LocalTime.of(2, 30))
        assertEquals(at("2026-03-29T03:30", berlin).toInstant(), gap.toInstant())

        val morning = ReminderSchedule.nextDaily(at("2026-03-28T23:00", berlin), eight)
        assertEquals(at("2026-03-29T08:00", berlin), morning)
        assertEquals(8 * 3600L, morning.toEpochSecond() - at("2026-03-28T23:00", berlin).toEpochSecond())

        val sameMorning = ReminderSchedule.nextDaily(at("2026-03-29T01:30", berlin), LocalTime.of(3, 30))
        assertEquals(at("2026-03-29T03:30", berlin), sameMorning)
        assertEquals(3600L, sameMorning.toEpochSecond() - at("2026-03-29T01:30", berlin).toEpochSecond())
    }

    @Test
    fun dailyReminderAcrossFallBackDstInBerlin() {
        val berlin = ZoneId.of("Europe/Berlin")
        // Last Sunday of October 2026 is 2026-10-25 (03:00 CEST -> 02:00 CET).
        val beforeMidnight = at("2026-10-24T23:30", berlin)
        val morning = ReminderSchedule.nextDaily(beforeMidnight, eight)
        assertEquals(at("2026-10-25T08:00", berlin), morning)
        assertEquals(9 * 3600L + 1800L, morning.toEpochSecond() - beforeMidnight.toEpochSecond())

        // 02:30 happens twice on 2026-10-25; ZonedDateTime picks the earlier (+02:00) offset.
        val firstOverlap = ZonedDateTime.of(2026, 10, 25, 2, 15, 0, 0, berlin).withEarlierOffsetAtOverlap()
        assertEquals(
            ZonedDateTime.of(2026, 10, 25, 2, 30, 0, 0, berlin).withEarlierOffsetAtOverlap(),
            ReminderSchedule.nextDaily(firstOverlap, LocalTime.of(2, 30)),
        )

        // Once in the second (+01:00) pass of 02:15, the earlier 02:30+02:00 is already past, so move to Monday.
        val secondOverlap = ZonedDateTime.of(2026, 10, 25, 2, 15, 0, 0, berlin).withLaterOffsetAtOverlap()
        assertEquals(
            at("2026-10-26T02:30", berlin),
            ReminderSchedule.nextDaily(secondOverlap, LocalTime.of(2, 30)),
        )
    }

    @Test
    fun periodReminderComesThreeDaysAhead() {
        assertEquals(
            at("2026-10-12T08:00"),
            ReminderSchedule.periodReminder(at("2026-10-07T12:00"), LocalDate.of(2026, 10, 15), eight, 3),
        )
    }

    @Test
    fun noPeriodReminderOnceItsMomentHasPassed() {
        assertNull(ReminderSchedule.periodReminder(at("2026-10-13T09:00"), LocalDate.of(2026, 10, 15), eight, 3))
        assertNull(ReminderSchedule.periodReminder(at("2026-10-07T09:00"), null, eight, 3))
    }

    @Test
    fun parsesStoredAndTwentyFourHourTimes() {
        assertEquals(LocalTime.of(8, 0), ReminderTime.parse("08:00 AM"))
        assertEquals(LocalTime.of(19, 30), ReminderTime.parse("07:30 pm"))
        assertEquals(LocalTime.of(19, 45), ReminderTime.parse("19:45"))
        assertEquals(ReminderTime.DEFAULT, ReminderTime.parse("not a time"))
        assertEquals(ReminderTime.WELLBEING_DEFAULT, ReminderTime.parse("not a time", ReminderTime.WELLBEING_DEFAULT))
    }

    @Test
    fun formatRoundTrips() {
        val time = LocalTime.of(21, 5)
        assertEquals("09:05 PM", ReminderTime.format(time))
        assertEquals(time, ReminderTime.parse(ReminderTime.format(time)))
    }

    @Test
    fun remindersPauseWhileADateIsSimulatedAndComeBackOnReset() {
        val profile = UserProfile(onboardingCompleted = true)
        assertTrue(ReminderSchedule.remindersActive(profile))
        assertFalse(ReminderSchedule.remindersActive(profile.copy(simulatedDate = LocalDate.of(2027, 1, 1))))
        assertTrue(ReminderSchedule.remindersActive(profile.copy(simulatedDate = null)))
        assertFalse(ReminderSchedule.remindersActive(UserProfile()))
        assertFalse(ReminderSchedule.remindersActive(profile, PartnerRole.PARTNER))
        assertTrue(ReminderSchedule.remindersActive(profile, PartnerRole.TRACKER))
    }

    @Test
    fun yearBoundaryAndUsDstScheduleASingleInstant() {
        val ny = ZoneId.of("America/New_York")
        assertEquals(
            at("2027-01-01T00:15", ny),
            ReminderSchedule.nextDaily(at("2026-12-31T23:30", ny), LocalTime.of(0, 15)),
        )
        assertEquals(
            at("2026-01-01T08:00", ny),
            ReminderSchedule.nextDaily(at("2025-12-31T22:00", ny), eight),
        )

        // 2026-03-08 is the US spring-forward, 02:00 -> 03:00.
        val spring = ReminderSchedule.nextDaily(at("2026-03-08T01:30", ny), LocalTime.of(2, 30))
        assertEquals(at("2026-03-08T03:30", ny).toInstant(), spring.toInstant())

        val periodOnGap = ReminderSchedule.periodReminder(
            at("2026-03-07T12:00", ny),
            LocalDate.of(2026, 3, 11),
            LocalTime.of(2, 30),
            daysBefore = 3,
        )
        assertEquals(at("2026-03-08T03:30", ny).toInstant(), periodOnGap!!.toInstant())

        // 2026-11-01 is the US fall-back. Once the second 01:15 has started, 01:30 has already happened.
        val secondPass = ZonedDateTime.of(2026, 11, 1, 1, 15, 0, 0, ny).withLaterOffsetAtOverlap()
        assertEquals(
            at("2026-11-02T01:30", ny).toInstant(),
            ReminderSchedule.nextDaily(secondPass, LocalTime.of(1, 30)).toInstant(),
        )
    }

    @Test
    fun periodReminderComesOncePerCycleUnlessTheDateMovedFiveDays() {
        val start = LocalDate.of(2026, 12, 1)
        val announced = LocalDate.of(2026, 12, 29)
        val sent = UserProfile(periodReminderSentFor = start, periodReminderSentDate = announced)
        assertTrue(ReminderSchedule.periodReminderSent(sent, start, announced.plusDays(4)))
        assertFalse(ReminderSchedule.periodReminderSent(sent, start, announced.plusDays(8)))
        // A new cycle starts over.
        assertFalse(ReminderSchedule.periodReminderSent(sent, start.plusDays(28), announced))
        // Sent before the date was kept: once per cycle, as before.
        assertTrue(ReminderSchedule.periodReminderSent(UserProfile(periodReminderSentFor = start), start, announced.plusDays(8)))
    }
}
