package com.solene.app.data.partner

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PartnerTipsTest {

    // The practical tips, without the daily treat and fact at the end.
    private fun titles(tips: List<PartnerTip>) = tips.dropLast(2).map { it.title }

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
        val dueToday = partnerTips(false, 28, 3, 0, emptySet(), null)
        assertEquals(listOf("Their period is close", "Stock up"), titles(dueToday))
        assertTrue(dueToday[0].body.startsWith("It's due today."))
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

    private val day = LocalDate.of(2026, 12, 7)

    // One input per stage: period early and later, after the period, fertile, before, late, each trimester, nothing known.
    private val stages: List<(LocalDate) -> List<PartnerTip>> = listOf(
        { partnerTips(true, 1, 1, null, emptySet(), null, it) },
        { partnerTips(true, 4, 1, null, emptySet(), null, it) },
        { partnerTips(false, 8, 1, 20, emptySet(), null, it) },
        { partnerTips(false, 14, 2, 14, emptySet(), null, it) },
        { partnerTips(false, 25, 3, 3, emptySet(), null, it) },
        { partnerTips(false, 32, null, -3, emptySet(), null, it) },
        { partnerTips(false, null, null, null, emptySet(), 8, it) },
        { partnerTips(false, null, null, null, emptySet(), 20, it) },
        { partnerTips(false, null, null, null, emptySet(), 32, it) },
        { partnerTips(false, null, null, null, emptySet(), null, it) },
    )

    @Test
    fun progesteroneFactGivesBothTemperatureUnits() {
        val fact = (0L..14L).firstNotNullOf { offset ->
            partnerTips(false, 25, 3, 3, emptySet(), null, day.plusDays(offset))
                .last()
                .body
                .takeIf { "0.3" in it }
        }
        assertTrue(fact.contains("0.3 to 0.5 °C"))
        assertTrue(fact.contains("0.5 to 0.9 °F"))
    }

    @Test
    fun treatAndFactComeLastAndLabelled() {
        stages.forEach { stage ->
            val tips = stage(day)
            assertEquals(listOf("Treat idea", "Did you know?"), tips.takeLast(2).map { it.title })
            assertTrue(tips.takeLast(2).all { it.body.isNotBlank() })
        }
    }

    @Test
    fun sameAllDayNewTheNext() {
        stages.forEach { stage ->
            assertEquals(stage(day), stage(day))
            assertNotEquals(stage(day).last(), stage(day.plusDays(1)).last())
            assertNotEquals(stage(day)[stage(day).size - 2], stage(day.plusDays(1))[stage(day).size - 2])
        }
    }

    @Test
    fun everyStageHasItsOwnPool() {
        val pools = stages.map { stage ->
            val days = (0L until 30L).map { stage(day.plusDays(it)) }
            val treats = days.map { it[it.size - 2].body }.toSet()
            val facts = days.map { it.last().body }.toSet()
            assertTrue(treats.size >= 6 && facts.size >= 6)
            treats + facts
        }
        assertEquals(stages.size, pools.toSet().size)
    }

    @Test
    fun extremesStillReturnTips() {
        val inputs = listOf(
            partnerTips(false, null, null, null, emptySet(), null, LocalDate.MIN),
            partnerTips(true, 1, 1, null, setOf("Cramps", "Headache", "Nausea", "Swelling"), 12, LocalDate.MAX),
            partnerTips(false, 200, null, -40, emptySet(), null, LocalDate.of(1969, 12, 31)),
            partnerTips(false, null, null, null, emptySet(), 0, LocalDate.of(1970, 1, 1)),
            partnerTips(false, null, null, null, emptySet(), -3, LocalDate.of(2026, 1, 1)),
            partnerTips(false, null, null, null, setOf("not a real chip"), 40),
        )
        inputs.forEach { tips ->
            assertTrue(tips.size >= 2)
            assertEquals(listOf("Treat idea", "Did you know?"), tips.takeLast(2).map { it.title })
            assertTrue(tips.all { it.body.isNotEmpty() })
        }
    }
}
