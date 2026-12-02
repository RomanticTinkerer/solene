package com.solene.app.data.pregnancy

import com.solene.app.data.datastore.PregnancyRecord
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PostpartumTest {

    private val ended = LocalDate.of(2026, 9, 1)

    private fun record(outcome: String?, endedDate: LocalDate? = ended, hide: Boolean = false) =
        PregnancyRecord("p", "2025-11-25", "2026-09-01", endedDate?.toString(), hide, outcome)

    private fun birthOn(day: Long, breastfeeding: Boolean = false) =
        Postpartum.info(listOf(record(Postpartum.BIRTH)), ended.plusDays(day), breastfeeding)

    @Test
    fun weekCountsBirthDayAsWeekOneAndDay84AsWeekTwelve() {
        assertEquals(1, Postpartum.weekAfter(ended, ended))
        assertEquals(1, Postpartum.weekAfter(ended, ended.plusDays(7)))
        assertEquals(2, Postpartum.weekAfter(ended, ended.plusDays(8)))
        assertEquals(3, Postpartum.weekAfter(ended, ended.plusDays(20)))
        assertEquals(12, Postpartum.weekAfter(ended, ended.plusDays(84)))
    }

    @Test
    fun birthWindowIsDay0ThroughDay84() {
        assertEquals(1, birthOn(0)?.week)
        assertEquals(12, birthOn(84)?.week)
        assertNull(birthOn(85))
        assertNull(birthOn(-1))
    }

    @Test
    fun lossShowsOnlyTheGentleLineForSixWeeks() {
        val loss = listOf(record(Postpartum.LOSS))
        val info = Postpartum.info(loss, ended.plusDays(10), breastfeeding = true)!!
        assertNull(info.week)
        assertEquals(1, info.lines.size)
        assertTrue(info.lines.single().startsWith("We're sorry for your loss."))
        assertEquals("pregnancy-loss", info.articleId)
        assertFalse(info.lines.single().contains("baby", ignoreCase = true))
        assertTrue(Postpartum.info(loss, ended.plusDays(42), false) != null)
        assertNull(Postpartum.info(loss, ended.plusDays(43), false))
    }

    @Test
    fun noOutcomeHiddenOrActiveShowsNothing() {
        val day = ended.plusDays(10)
        assertNull(Postpartum.info(listOf(record(null)), day, false))
        assertNull(Postpartum.info(listOf(record(Postpartum.BIRTH, hide = true)), day, false))
        assertNull(Postpartum.info(listOf(record(Postpartum.BIRTH), record(null, endedDate = null)), day, false))
        assertNull(Postpartum.info(emptyList(), day, false))
    }

    @Test
    fun periodLineFollowsBreastfeedingAndCheckLineStartsAtWeekSix() {
        val notFeeding = birthOn(20)!!.lines
        val feeding = birthOn(20, breastfeeding = true)!!.lines
        assertTrue(notFeeding.any { it.startsWith("Your first period often comes back 5 to 8 weeks") })
        assertTrue(feeding.any { it.startsWith("Periods can take months to come back while breastfeeding") })
        assertFalse(feeding.any { it.contains("5 to 8 weeks") })
        assertFalse(notFeeding.any { it.contains("6 week check") })
        assertTrue(birthOn(36)!!.lines.any { it.contains("6 week check") })
        assertEquals("after-birth", birthOn(20)!!.articleId)
    }

    @Test
    fun oldRecordJsonWithoutOutcomeStillDecodes() {
        val old = """{"id":"p","lastPeriodDate":"2025-11-25","dueDate":"2026-09-01","endedDate":"2026-09-01","hideAfterEnd":false}"""
        assertNull(Json.decodeFromString(PregnancyRecord.serializer(), old).outcome)
    }
}
