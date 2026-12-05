package com.solene.app.data.healthconnect

import androidx.health.connect.client.records.MenstruationFlowRecord
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class MenstruationWriteBackTest {

    private val date = LocalDate.of(2026, 3, 4)

    private fun day(bleeding: BleedingIntensity?, excluded: Boolean = false) =
        CycleDay(date = date, bleeding = bleeding, bleedingExcluded = excluded)

    @Test
    fun skippedWhenToggleIsOff() {
        assertNull(planMenstruationWriteBack(enabled = false, previous = null, updated = day(BleedingIntensity.HEAVY)))
        assertNull(planMenstruationWriteBack(enabled = false, previous = day(BleedingIntensity.HEAVY), updated = day(null)))
    }

    @Test
    fun writtenFlowReadsBackAsTheSameIntensity() {
        for (intensity in listOf(BleedingIntensity.LIGHT, BleedingIntensity.MEDIUM, BleedingIntensity.HEAVY)) {
            val change = planMenstruationWriteBack(enabled = true, previous = null, updated = day(intensity))!!
            assertEquals(date, change.date)
            assertEquals(intensity, mapMenstruationFlow(change.flow!!))
        }
    }

    @Test
    fun clearingSpottingOrExcludingDeletesTheRecord() {
        val logged = day(BleedingIntensity.MEDIUM)
        assertEquals(MenstruationWriteBack(date, null), planMenstruationWriteBack(true, logged, day(null)))
        assertEquals(MenstruationWriteBack(date, null), planMenstruationWriteBack(true, logged, day(BleedingIntensity.SPOTTING)))
        assertEquals(
            MenstruationWriteBack(date, null),
            planMenstruationWriteBack(true, logged, day(BleedingIntensity.MEDIUM, excluded = true)),
        )
    }

    @Test
    fun changedIntensityUpdatesAndUnchangedDoesNothing() {
        assertEquals(
            MenstruationWriteBack(date, MenstruationFlowRecord.FLOW_HEAVY),
            planMenstruationWriteBack(true, day(BleedingIntensity.LIGHT), day(BleedingIntensity.HEAVY)),
        )
        assertNull(planMenstruationWriteBack(true, day(BleedingIntensity.LIGHT), day(BleedingIntensity.LIGHT).copy(note = "x")))
        assertNull(planMenstruationWriteBack(true, null, day(BleedingIntensity.SPOTTING)))
    }
}
