package com.solene.app.ui.log

import com.solene.app.domain.model.DesireLevel
import com.solene.app.domain.model.Exercise
import com.solene.app.domain.model.Medication
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TestResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DayLogSectionVisibilityTest {

    private val empty = DayLogUiState(date = LocalDate.of(2026, 1, 1))
    private val allHidden = DayLogSection.entries.map { it.name }.toSet()

    @Test
    fun notHiddenIsShown() {
        DayLogSection.entries.forEach { assertTrue(it.isShown(emptySet(), empty)) }
    }

    @Test
    fun hiddenAndEmptyIsHidden() {
        DayLogSection.entries.forEach { assertFalse(it.name, it.isShown(allHidden, empty)) }
    }

    @Test
    fun hiddenWithDataIsShownForEverySection() {
        val withData: Map<DayLogSection, List<DayLogUiState>> = mapOf(
            DayLogSection.MOOD to listOf(empty.copy(moods = setOf(Mood.HAPPY))),
            DayLogSection.PAIN to listOf(empty.copy(pain = setOf(PainType.CRAMPS))),
            DayLogSection.SYMPTOMS to listOf(empty.copy(symptoms = setOf(Symptom.ACNE))),
            DayLogSection.MEDICATION to listOf(empty.copy(medication = setOf(Medication.PAIN_RELIEF))),
            DayLogSection.DESIRE to listOf(empty.copy(desire = DesireLevel.HIGH)),
            DayLogSection.SEX to listOf(empty.copy(sex = SexActivity.PROTECTED)),
            DayLogSection.TESTS to listOf(
                empty.copy(ovulationTest = TestResult.POSITIVE),
                empty.copy(pregnancyTest = TestResult.NEGATIVE),
            ),
            DayLogSection.EXERCISE to listOf(empty.copy(exercise = setOf(Exercise.YOGA))),
            DayLogSection.TAGS to listOf(empty.copy(tags = setOf("travel"))),
            DayLogSection.NOTE to listOf(empty.copy(note = "hi")),
        )

        assertEqualsAllSectionsCovered(withData.keys)
        withData.forEach { (section, states) ->
            states.forEach { state ->
                assertTrue("${section.name} should show when it has data", section.isShown(allHidden, state))
            }
        }
        assertFalse(DayLogSection.NOTE.isShown(allHidden, empty.copy(note = "  ")))
    }

    private fun assertEqualsAllSectionsCovered(covered: Set<DayLogSection>) {
        assertTrue(covered == DayLogSection.entries.toSet())
    }
}
