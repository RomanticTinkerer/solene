package com.solene.app.ui.you

import com.solene.app.R
import com.solene.app.domain.model.BodyUnit
import com.solene.app.domain.model.formatWeightNumber
import com.solene.app.text.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouBodyMeasuresTest {

    @Test
    fun editingWeightKeepsAHeightThatDoesNotRoundTripThroughInches() {
        val draft = BodyMeasureDraft(
            unit = BodyUnit.IMPERIAL,
            feetText = "5",
            inchesText = "6",
            weightText = "150",
            weightEdited = true,
            storedHeightCm = 167,
        )
        val (height, weight) = draft.toStoredMeasures().getOrThrow()
        assertEquals(167, height)
        assertEquals("150.0", formatWeightNumber(weight!!, BodyUnit.IMPERIAL))
    }

    @Test
    fun fiveFootSixAndOneFiftyPoundsSurviveAUnitChange() {
        val entered = BodyMeasureDraft(
            unit = BodyUnit.IMPERIAL,
            feetText = "5",
            inchesText = "6",
            weightText = "150",
            heightEdited = true,
            weightEdited = true,
        )
        val metric = entered.withBodyUnit(BodyUnit.METRIC).draft
        assertEquals("168", metric.heightCmText)
        val back = metric.withBodyUnit(BodyUnit.IMPERIAL).draft
        assertEquals("5", back.feetText)
        assertEquals("6", back.inchesText)
        assertEquals("150.0", back.weightText)
        val (height, weight) = back.toStoredMeasures().getOrThrow()
        assertEquals(168, height)
        assertEquals("150.0", formatWeightNumber(weight!!, BodyUnit.IMPERIAL))
    }

    @Test
    fun switchingUnitsKeepsAnUneditedHeightAndConvertsTheTypedWeight() {
        val draft = BodyMeasureDraft(
            unit = BodyUnit.IMPERIAL,
            feetText = "5",
            inchesText = "6",
            weightText = "151",
            weightEdited = true,
            storedHeightCm = 167,
            storedWeightKg = 60f,
        )
        val metric = draft.withBodyUnit(BodyUnit.METRIC)
        assertNull(metric.error)
        assertEquals("167", metric.draft.heightCmText)
        assertFalse(metric.draft.heightEdited)
        assertTrue(metric.draft.weightEdited)
        val (height, weight) = metric.draft.toStoredMeasures().getOrThrow()
        assertEquals(167, height)
        assertEquals("151.0", formatWeightNumber(weight!!, BodyUnit.IMPERIAL))
    }

    @Test
    fun aBadHeightIsDroppedWhenTheUnitChangesAndTheWeightIsKept() {
        val draft = BodyMeasureDraft(
            unit = BodyUnit.IMPERIAL,
            feetText = "nope",
            inchesText = "6",
            weightText = "150",
            heightEdited = true,
            weightEdited = true,
            storedHeightCm = 167,
        )
        val metric = draft.withBodyUnit(BodyUnit.METRIC)
        assertEquals(text(R.string.units_enter_numbers), metric.error)
        assertEquals("167", metric.draft.heightCmText)
        assertFalse(metric.draft.heightEdited)
        assertEquals("150.0", metric.draft.withBodyUnit(BodyUnit.IMPERIAL).draft.weightText)
    }
}
