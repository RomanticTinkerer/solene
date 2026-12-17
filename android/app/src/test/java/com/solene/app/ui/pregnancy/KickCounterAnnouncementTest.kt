package com.solene.app.ui.pregnancy

import com.solene.app.R
import com.solene.app.data.datastore.KickSession
import com.solene.app.text.text
import org.junit.Assert.assertEquals
import org.junit.Test

class KickCounterAnnouncementTest {

    @Test
    fun initialLoadProducesNoAnnouncement() {
        val active = listOf(KickSession(id = "s1", startedAtEpochMs = 1_000L, count = 2))
        assertEquals(Spoken(), nextKickAnnouncement(previous = null, current = active, lastAnnouncement = Spoken()))
    }

    @Test
    fun startIncrementBatchAndFinishAnnounceCurrentCount() {
        val started = listOf(KickSession(id = "s1", startedAtEpochMs = 1_000L, count = 0))
        val startNote = nextKickAnnouncement(previous = emptyList(), current = started, lastAnnouncement = Spoken())
        assertEquals(Spoken(res = R.string.pregnancy_kick_started), startNote)

        val one = listOf(KickSession(id = "s1", startedAtEpochMs = 1_000L, count = 1))
        val oneNote = nextKickAnnouncement(previous = started, current = one, lastAnnouncement = startNote)
        assertEquals(Spoken(plural = R.plurals.pregnancy_kick_recorded, quantity = 1, args = listOf(1)), oneNote)

        // Rapid consecutive taps that collapse to count 3 still announce 3, never a stale 2.
        val three = listOf(KickSession(id = "s1", startedAtEpochMs = 1_000L, count = 3))
        val threeNote = nextKickAnnouncement(previous = one, current = three, lastAnnouncement = oneNote)
        assertEquals(Spoken(plural = R.plurals.pregnancy_kick_recorded, quantity = 3, args = listOf(3)), threeNote)

        val finished = listOf(
            KickSession(id = "s1", startedAtEpochMs = 1_000L, endedAtEpochMs = 61_000L, count = 3),
        )
        val finishNote = nextKickAnnouncement(previous = three, current = finished, lastAnnouncement = threeNote)
        assertEquals(
            Spoken(
                plural = R.plurals.pregnancy_kick_finished,
                quantity = 3,
                args = listOf(3, text(R.string.contraction_spoken_min, 1L)),
            ),
            finishNote,
        )
    }
}
