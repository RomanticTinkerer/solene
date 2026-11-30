package com.solene.app.data.prediction

import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.domain.model.CompletedCycle
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CycleHistoryPregnancyTest {

    @Test
    fun skipsIntervalOverlappingPregnancyAndResumesOnNextPeriod() {
        val p1 = LocalDate.of(2025, 1, 1)
        val p2 = p1.plusDays(28)       // Jan 29 -> 28d cycle [p1, p2)
        val p3 = p2.plusDays(29)       // Feb 27 -> 29d cycle [p2, p3); LMP of pregnancy
        val ended = LocalDate.of(2025, 12, 1)
        val p4 = LocalDate.of(2026, 1, 15) // 322 days after p3; first period after pregnancy
        val p5 = p4.plusDays(28)       // Feb 12 -> 28d resumed cycle [p4, p5)

        val pregnancy = PregnancyRecord(
            id = "preg-1",
            lastPeriodDate = p3.toString(),
            dueDate = p3.plusDays(280).toString(),
            endedDate = ended.toString(),
        )

        val cycles = CycleHistory.completedCycles(
            starts = listOf(p1, p2, p3, p4, p5),
            setupLengths = emptyList(),
            setupStart = null,
            pregnancies = listOf(pregnancy),
        )

        assertEquals(
            listOf(
                CompletedCycle(p1, 28),
                CompletedCycle(p2, 29),
                CompletedCycle(p4, 28),
            ),
            cycles,
        )
    }

    @Test
    fun skipsMidPregnancyBleedingIntervalsToo() {
        val p1 = LocalDate.of(2025, 1, 1)
        val p2 = p1.plusDays(28) // LMP
        val midBleed = p2.plusDays(45)
        val ended = p2.plusDays(90) // Early loss
        val p3 = ended.plusDays(35)
        val p4 = p3.plusDays(29)

        val pregnancy = PregnancyRecord(
            id = "preg-loss",
            lastPeriodDate = p2.toString(),
            dueDate = p2.plusDays(280).toString(),
            endedDate = ended.toString(),
            hideAfterEnd = true,
        )

        val cycles = CycleHistory.completedCycles(
            starts = listOf(p1, p2, midBleed, p3, p4),
            setupLengths = listOf(27),
            setupStart = p1,
            pregnancies = listOf(pregnancy),
        )

        assertEquals(
            listOf(
                CompletedCycle(p1.minusDays(27), 27, enteredAtSetup = true),
                CompletedCycle(p1, 28),
                CompletedCycle(p3, 29),
            ),
            cycles,
        )
    }
}
