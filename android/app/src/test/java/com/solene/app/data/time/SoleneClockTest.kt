package com.solene.app.data.time

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

class SoleneClockTest {

    private val zone = ZoneId.of("Europe/Berlin")
    private val real = Clock.fixed(Instant.parse("2026-11-30T09:15:00Z"), zone)

    @Test
    fun simulatedDateMovesEveryReadAndResetGoesBack() {
        val clock = SoleneClock(real)
        assertEquals(LocalDate.of(2026, 11, 30), LocalDate.now(clock))

        clock.simulatedDate = LocalDate.of(2027, 2, 14)
        assertEquals(LocalDate.of(2027, 2, 14), LocalDate.now(clock))
        assertEquals(YearMonth.of(2027, 2), YearMonth.now(clock))
        val now = ZonedDateTime.now(clock)
        assertEquals(LocalDate.of(2027, 2, 14), now.toLocalDate())
        assertEquals(LocalTime.of(10, 15), now.toLocalTime())

        clock.simulatedDate = null
        assertEquals(ZonedDateTime.now(real), ZonedDateTime.now(clock))
    }
}
