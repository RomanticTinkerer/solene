package com.solene.app.data.partner

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PartnerOvernightTest {
    @Test
    fun schedulesWhenPairedAndOnForEitherRole() {
        PartnerRole.entries.forEach { role ->
            assertTrue(overnightSchedule(paired = true, enabled = true, role = role))
            assertFalse(overnightSchedule(paired = false, enabled = true, role = role))
            assertFalse(overnightSchedule(paired = true, enabled = false, role = role))
            assertFalse(overnightSchedule(paired = false, enabled = false, role = role))
        }
    }

    @Test
    fun stopReschedulesARunningJobAndIgnoresAnIdleOne() {
        val started = onOvernightStart(OvernightBook())
        assertTrue(started.running)
        val (stopped, reschedule) = onOvernightStop(started)
        assertFalse(stopped.running)
        assertTrue(reschedule)
        val (idle, again) = onOvernightStop(stopped)
        assertFalse(idle.running)
        assertFalse(again)
        assertFalse(onOvernightFinished(started).running)
    }
}
