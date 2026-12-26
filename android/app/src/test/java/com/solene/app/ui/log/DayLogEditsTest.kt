package com.solene.app.ui.log

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixOpening
import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Medication
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.PeriodProduct
import com.solene.app.domain.model.Symptom
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class DayLogEditsTest {

    private val empty = CycleDay(date = LocalDate.of(2026, 10, 7))

    @Test
    fun symptomFromAReminderSurvivesSavingTheOpenLog() {
        val opened = empty.copy(moods = listOf(Mood.entries[0]), note = "hi")
        val stored = opened.copy(moods = listOf(Mood.entries[0], Mood.TIRED), pain = listOf(PainType.CRAMPS))
        val edited = opened.copy(mucus = MucusQuality.CREAMY, note = "hello")

        assertEquals(stored.copy(mucus = MucusQuality.CREAMY, note = "hello"), stored.withEdits(opened, edited))
    }

    @Test
    fun listsChangeItemByItem() {
        val (a, b, c) = Symptom.entries
        val opened = empty.copy(symptoms = listOf(a, b), tags = listOf("gym", "travel"))
        val stored = empty.copy(symptoms = listOf(b, a), tags = listOf("gym", "late", "travel"))
        val edited = empty.copy(symptoms = listOf(a, c), tags = listOf("gym", "work"), medication = listOf(Medication.entries[0]))

        val saved = stored.withEdits(opened, edited)
        assertEquals(listOf(a, c), saved.symptoms)
        assertEquals(listOf("gym", "late", "work"), saved.tags)
        assertEquals(listOf(Medication.entries[0]), saved.medication)
    }

    @Test
    fun unchangedFieldsKeepWhatIsStoredNow() {
        val opened = empty.copy(
            bleeding = BleedingIntensity.LIGHT,
            temperature = 36.5,
            cervix = CervixState(opening = CervixOpening.entries[0]),
        )
        val stored = opened.copy(
            bleeding = BleedingIntensity.HEAVY,
            temperature = 36.7,
            temperatureExcluded = true,
            cervix = CervixState(opening = CervixOpening.entries[0], firmness = CervixFirmness.entries[0]),
        )
        assertEquals(stored, stored.withEdits(opened, opened))

        val cleared = stored.withEdits(opened, opened.copy(temperature = null, cervix = null))
        assertEquals(null, cleared.temperature)
        assertEquals(false, cleared.temperatureExcluded)
        assertEquals(CervixState(firmness = CervixFirmness.entries[0]), cleared.cervix)
        assertEquals(BleedingIntensity.HEAVY, cleared.bleeding)
    }

    @Test
    fun takingTheBleedingOffTakesItsProductsAlong() {
        val opened = empty.copy(bleeding = BleedingIntensity.LIGHT, periodProducts = listOf(PeriodProduct.PAD))
        val stored = opened.copy(periodProducts = listOf(PeriodProduct.PAD, PeriodProduct.CUP), bleedingExcluded = true)

        assertEquals(empty, stored.withEdits(opened, empty))
        assertEquals(
            listOf(PeriodProduct.TAMPON, PeriodProduct.CUP),
            stored.withEdits(opened, opened.copy(periodProducts = listOf(PeriodProduct.TAMPON))).periodProducts,
        )
    }

    @Test
    fun prefilledTemperatureOnlyFillsAGap() {
        val edited = empty.copy(temperature = 36.4)
        val stored = empty.copy(temperature = 36.8, temperatureExcluded = true)

        assertEquals(36.4, empty.withEdits(empty, edited, prefilled = true).temperature!!, 0.0)
        assertEquals(stored, stored.withEdits(empty, edited, prefilled = true))
        assertEquals(36.4, stored.withEdits(empty, edited).temperature!!, 0.0)
    }

    @Test
    fun theMarkThatAPeriodStartedStaysUntilTheBleedingGoes() {
        val stored = empty.copy(bleeding = BleedingIntensity.MEDIUM, periodStarted = true)
        // The day log never shows the mark, so what it saves has none.
        val opened = stored.copy(periodStarted = false)

        assertEquals(true, stored.withEdits(opened, opened.copy(bleeding = BleedingIntensity.LIGHT, note = "x")).periodStarted)
        assertEquals(false, stored.withEdits(opened, opened.copy(bleeding = null)).periodStarted)
    }
}
