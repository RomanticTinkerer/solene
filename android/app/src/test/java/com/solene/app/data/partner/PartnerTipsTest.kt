package com.solene.app.data.partner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PartnerTipsTest {

    private fun titles(tips: List<PartnerTip>) = tips.map { it.title }

    @Test
    fun periodWithCramps() {
        val tips = partnerTips(true, 1, 1, null, setOf("Cramps"), null)
        assertEquals(
            listOf("Help them get comfy", "Help with the aches", "Take something off their plate", "Don't take the mood personally"),
            titles(tips),
        )
        assertTrue(tips[1].body.contains("doctor"))
    }

    @Test
    fun daysBeforePeriod() {
        val tips = partnerTips(false, 25, 3, 3, emptySet(), null)
        assertEquals(listOf("Their period is close", "Stock up"), titles(tips))
        assertTrue(tips[0].body.startsWith("It's due in about 3 days."))
        assertTrue(partnerTips(false, 27, 3, 1, emptySet(), null)[0].body.startsWith("It's due tomorrow."))
    }

    @Test
    fun pregnancyIgnoresCycleAndPointsPainToMidwife() {
        val tips = partnerTips(true, 2, 2, 3, setOf("cramps", "Nausea"), 8)
        assertEquals(
            listOf("The early weeks", "Take pain seriously", "Settle their stomach", "Ask, don't guess"),
            titles(tips),
        )
        assertEquals("The last stretch", partnerTips(false, null, null, null, emptySet(), 30)[0].title)
    }

    @Test
    fun nothingKnownFallsBack() {
        assertEquals(
            listOf("Just ask", "Little things count"),
            titles(partnerTips(false, null, null, null, emptySet(), null)),
        )
        assertEquals(
            listOf("Fertile window", "Just ask"),
            titles(partnerTips(false, 14, 2, 14, emptySet(), null)),
        )
    }
}
