package com.solene.app.ui.pregnancy

import com.solene.app.data.datastore.KickSession
import org.junit.Assert.assertEquals
import org.junit.Test

class KickCounterAnnouncementTest {

    @Test
    fun initialLoadProducesNoAnnouncement() {
        val active = listOf(KickSession(id = "s1", startedAtEpochMs = 1_000L, count = 2))
        assertEquals("", nextKickAnnouncement(previous = null, current = active, lastAnnouncement = ""))
    }

    @Test
    fun startIncrementBatchAndFinishAnnounceCurrentCount() {
        val started = listOf(KickSession(id = "s1", startedAtEpochMs = 1_000L, count = 0))
        val startNote = nextKickAnnouncement(previous = emptyList(), current = started, lastAnnouncement = "")
        assertEquals("Kick counting session started", startNote)

        val one = listOf(KickSession(id = "s1", startedAtEpochMs = 1_000L, count = 1))
        val oneNote = nextKickAnnouncement(previous = started, current = one, lastAnnouncement = startNote)
        assertEquals("1 movement recorded", oneNote)

        // Rapid consecutive taps that collapse to count 3 still announce 3, never a stale 2.
        val three = listOf(KickSession(id = "s1", startedAtEpochMs = 1_000L, count = 3))
        val threeNote = nextKickAnnouncement(previous = one, current = three, lastAnnouncement = oneNote)
        assertEquals("3 movements recorded", threeNote)

        val finished = listOf(
            KickSession(id = "s1", startedAtEpochMs = 1_000L, endedAtEpochMs = 61_000L, count = 3),
        )
        val finishNote = nextKickAnnouncement(previous = three, current = finished, lastAnnouncement = threeNote)
        assertEquals("Session finished: 3 movements in 1 min", finishNote)
    }
}
