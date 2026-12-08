package com.solene.app.data.partner

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PartnerSyncLogTest {
    @Test
    fun keepsOnlyTheLast30EventsAndSkipsRepeatedListeningChanges() {
        repeat(40) { PartnerSyncLog.event(null, "event $it") }
        assertEquals(30, PartnerSyncLog.events.value.size)
        assertEquals("event 39", PartnerSyncLog.events.value.last().text)

        PartnerSyncLog.listening(PartnerTransport.WIFI, true)
        PartnerSyncLog.listening(PartnerTransport.WIFI, true)
        assertEquals(1, PartnerSyncLog.events.value.count { it.text == "Started listening" })
        assertTrue(PartnerSyncLog.transports.value.getValue(PartnerTransport.WIFI).listening)

        PartnerSyncLog.opened(Opened.Error.WRONG_KEY)
        assertEquals("Rejected update: WRONG_KEY", PartnerSyncLog.events.value.last().text)

        runBlocking {
            val outcome = PartnerSyncLog.push(PartnerTransport.WIFI, 128) { PushOutcome.REJECTED }
            assertEquals(PushOutcome.REJECTED, outcome)
        }
        val wifiLast = PartnerSyncLog.transports.value.getValue(PartnerTransport.WIFI).last!!
        assertFalse(wifiLast.ok)
        assertTrue(wifiLast.text.contains("Rejected", ignoreCase = true))

        PartnerSyncLog.clear()
        assertTrue(PartnerSyncLog.events.value.isEmpty())
        assertTrue(PartnerSyncLog.transports.value.values.none { it.listening || it.last != null })
    }
}
