package com.solene.app.data.pregnancy

import com.solene.app.data.datastore.PregnancyRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PregnancyPreviewTest {

    private val today = LocalDate.of(2026, 6, 15)

    @Test
    fun spanLandsOnTheRequestedWeekAndDay() {
        listOf(4 to 0, 12 to 3, 42 to 6).forEach { (week, day) ->
            val span = pregnancySpanFor(today, week, day)
            assertEquals(PregnancyDates.GestationalAge(week, day), PregnancyDates.gestationalAge(span.due, today))
            assertEquals(span.lastPeriod, PregnancyDates.effectiveStartDate(span.due))
        }
    }

    @Test
    fun spanClampsToTheHomeCardRange() {
        val low = pregnancySpanFor(today, week = 1, day = -2)
        assertEquals(PregnancyDates.GestationalAge(4, 0), PregnancyDates.gestationalAge(low.due, today))
        val high = pregnancySpanFor(today, week = 50, day = 9)
        assertEquals(PregnancyDates.GestationalAge(42, 6), PregnancyDates.gestationalAge(high.due, today))
    }

    @Test
    fun weekPreviewUpdatesTheActiveRecordAndKeepsTheRest() {
        val ended = PregnancyRecord("old", "2020-01-01", "2020-10-07", endedDate = "2020-09-01", outcome = Postpartum.BIRTH)
        val active = PregnancyRecord("live", "2026-01-01", "2026-10-08")
        val next = recordsForWeek(listOf(ended, active), today, week = 20, day = 1, newId = "new")
        assertEquals(listOf(ended), next.take(1))
        assertEquals("live", next[1].id)
        assertNull(next[1].endedDate)
        assertEquals(
            PregnancyDates.GestationalAge(20, 1),
            PregnancyDates.gestationalAge(LocalDate.parse(next[1].dueDate), today),
        )
    }

    @Test
    fun weekPreviewStartsARecordWhenNoneIsActive() {
        val next = recordsForWeek(emptyList(), today, week = 8, day = 2, newId = "new")
        assertEquals("new", next.single().id)
        assertNull(next.single().endedDate)
        assertEquals(
            PregnancyDates.GestationalAge(8, 2),
            PregnancyDates.gestationalAge(LocalDate.parse(next.single().dueDate), today),
        )
    }

    @Test
    fun endingPreviewShowsTheRealHomeCard() {
        val laterLoss = PregnancyRecord("later", "2024-01-01", "2024-10-07", endedDate = today.toString(), outcome = Postpartum.LOSS)
        val active = PregnancyRecord("live", "2026-01-01", "2026-10-08")
        val birth = recordsForEnding(listOf(laterLoss, active), today, Postpartum.BIRTH, daysSince = 20, newId = "new")
        val birthInfo = Postpartum.info(birth, today, breastfeeding = false)
        assertEquals("live", birth.single().id)
        assertEquals(Postpartum.weekAfter(today.minusDays(20), today), birthInfo?.week)
        assertEquals("after-birth", birthInfo?.articleId)

        val atStart = recordsForEnding(emptyList(), today, Postpartum.BIRTH, daysSince = 0, newId = "b")
        val atEnd = recordsForEnding(emptyList(), today, Postpartum.BIRTH, daysSince = 200, newId = "b")
        assertEquals(1, Postpartum.info(atStart, today, false)?.week)
        assertEquals(12, Postpartum.info(atEnd, today, false)?.week)

        val loss = recordsForEnding(listOf(laterLoss), today, Postpartum.LOSS, daysSince = 0, newId = "made")
        val lossInfo = Postpartum.info(loss, today, false)
        assertEquals("made", loss.single().id)
        assertNull(lossInfo?.week)
        assertEquals("pregnancy-loss", lossInfo?.articleId)
    }
}
