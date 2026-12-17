package com.solene.app.data.pregnancy

import com.solene.app.data.datastore.Appointment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class AppointmentsTest {

    private val today = LocalDate.of(2026, 12, 17)
    private val tenAm = 10 * 60

    @Test
    fun nextUpcomingIncludesTodayAndUntimedDays() {
        val items = listOf(
            visit("yesterday", "2026-12-16"),
            visit("morning", "2026-12-17", 9 * 60),
            visit("afternoon", "2026-12-17", 15 * 60),
            visit("untimed", "2026-12-17"),
            visit("tomorrow", "2026-12-18", 8 * 60),
            visit("bad", "nope", 10 * 60),
        )

        assertEquals("afternoon", Appointments.nextUpcoming(items, today, tenAm)?.id)
        assertEquals(
            listOf("afternoon", "untimed", "tomorrow"),
            Appointments.upcoming(items, today, tenAm).map { it.id },
        )
        assertEquals(
            listOf("morning", "yesterday"),
            Appointments.past(items, today, tenAm).map { it.id },
        )

        // 3:00 PM is still upcoming at 3:00, and it comes before an untimed visit the same day.
        assertEquals("afternoon", Appointments.nextUpcoming(items, today, 15 * 60)?.id)
        // Once 3:00 has passed, the untimed visit stays for the rest of today.
        assertEquals("untimed", Appointments.nextUpcoming(items, today, 16 * 60)?.id)
        assertEquals(
            "untimed",
            Appointments.nextUpcoming(listOf(visit("untimed", "2026-12-17")), today, 23 * 60)?.id,
        )
        assertNull(Appointments.nextUpcoming(listOf(visit("yesterday", "2026-12-16")), today, tenAm))
        assertNull(Appointments.nextUpcoming(emptyList(), today, 0))
    }

    private fun visit(id: String, date: String, timeMinutes: Int? = null) =
        Appointment(id = id, date = date, timeMinutes = timeMinutes, title = id)
}
