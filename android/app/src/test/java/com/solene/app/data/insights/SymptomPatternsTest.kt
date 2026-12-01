package com.solene.app.data.insights

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.Symptom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SymptomPatternsTest {

    private val start = LocalDate.of(2026, 1, 1)

    private fun periodDays(cycleStart: LocalDate, length: Int = 4): List<CycleDay> =
        (0 until length).map { offset ->
            CycleDay(date = cycleStart.plusDays(offset.toLong()), bleeding = BleedingIntensity.MEDIUM)
        }

    @Test
    fun findsPatternAcrossThreeOfFourCycles() {
        val starts = listOf(
            start,
            start.plusDays(28),
            start.plusDays(57),
            start.plusDays(85),
            start.plusDays(113),
        )
        val days = buildList {
            starts.forEach { addAll(periodDays(it)) }
            // Cycle 1: 2 days before next period
            add(CycleDay(date = starts[1].minusDays(2), pain = listOf(PainType.CRAMPS)))
            // Cycle 2: 1 and 2 days before next period
            add(CycleDay(date = starts[2].minusDays(2), pain = listOf(PainType.CRAMPS)))
            add(CycleDay(date = starts[2].minusDays(1), pain = listOf(PainType.CRAMPS)))
            // Cycle 3: 1 day before next period
            add(CycleDay(date = starts[3].minusDays(1), pain = listOf(PainType.CRAMPS)))
            // Cycle 4: another symptom so this cycle counts as logged
            add(CycleDay(date = starts[4].minusDays(3), moods = listOf(Mood.HAPPY)))
        }

        val patterns = findSymptomPatterns(days, starts)

        assertEquals(1, patterns.size)
        val pattern = patterns.single()
        assertEquals("Cramps", pattern.label)
        assertEquals(3, pattern.cycleCount)
        assertEquals(4, pattern.totalCycles)
        assertEquals("Cramps: usually 1 to 2 days before your period (3 of 4 cycles)", pattern.text)
    }

    @Test
    fun ignoresPatternSeenInOnlyTwoCycles() {
        val starts = listOf(start, start.plusDays(28), start.plusDays(56))
        val days = buildList {
            starts.forEach { addAll(periodDays(it)) }
            add(CycleDay(date = starts[1].minusDays(2), pain = listOf(PainType.BLOATING)))
            add(CycleDay(date = starts[2].minusDays(2), pain = listOf(PainType.BLOATING)))
        }

        assertTrue(findSymptomPatterns(days, starts).isEmpty())
    }

    @Test
    fun ignoresPatternInLessThanHalfOfLoggedCycles() {
        val starts = (0..7).map { start.plusDays(it * 28L) }
        val days = buildList {
            starts.forEach { addAll(periodDays(it)) }
            // 3 cycles with headache, 4 cycles with happy -> 3 of 7 cycles (< half)
            for (i in 1..3) {
                add(CycleDay(date = starts[i].minusDays(2), pain = listOf(PainType.HEADACHE)))
            }
            for (i in 4..7) {
                add(CycleDay(date = starts[i].minusDays(5), moods = listOf(Mood.HAPPY)))
            }
        }

        val patterns = findSymptomPatterns(days, starts)
        assertEquals(listOf("Happy"), patterns.map { it.label })
    }

    @Test
    fun computesMiddleRangeSpanAndSingleDayText() {
        val starts = listOf(
            start,
            start.plusDays(28),
            start.plusDays(56),
            start.plusDays(84),
        )
        val days = buildList {
            starts.forEach { addAll(periodDays(it)) }
            // Fatigue offsets: [1, 2, 3, 4, 5] -> 25th pct = 2, 75th pct = 4
            add(CycleDay(date = starts[1].minusDays(1), moods = listOf(Mood.TIRED)))
            add(CycleDay(date = starts[1].minusDays(2), moods = listOf(Mood.TIRED)))
            add(CycleDay(date = starts[2].minusDays(3), moods = listOf(Mood.TIRED)))
            add(CycleDay(date = starts[3].minusDays(4), moods = listOf(Mood.TIRED)))
            add(CycleDay(date = starts[3].minusDays(5), moods = listOf(Mood.TIRED)))
            // Acne always 1 day before period
            for (i in 1..3) {
                add(CycleDay(date = starts[i].minusDays(1), symptoms = listOf(Symptom.ACNE)))
            }
        }

        val patterns = findSymptomPatterns(days, starts)
        assertEquals(
            listOf(
                "Acne: usually 1 day before your period (3 of 3 cycles)",
                "Tired: usually 2 to 4 days before your period (3 of 3 cycles)",
            ),
            patterns.map { it.text },
        )
    }

    @Test
    fun detectsDuringPeriodCluster() {
        val starts = listOf(
            start,
            start.plusDays(28),
            start.plusDays(58),
            start.plusDays(85),
        )
        val days = buildList {
            for (i in 0..2) {
                val s = starts[i]
                add(CycleDay(date = s, bleeding = BleedingIntensity.HEAVY, pain = listOf(PainType.CRAMPS)))
                add(CycleDay(date = s.plusDays(1), bleeding = BleedingIntensity.MEDIUM, pain = listOf(PainType.CRAMPS)))
                add(CycleDay(date = s.plusDays(2), bleeding = BleedingIntensity.LIGHT))
                add(CycleDay(date = s.plusDays(3), bleeding = BleedingIntensity.SPOTTING))
            }
            addAll(periodDays(starts[3]))
        }

        val patterns = findSymptomPatterns(days, starts)

        assertEquals(1, patterns.size)
        assertEquals(
            "Cramps: usually during your period, days 1 to 2 (3 of 3 cycles)",
            patterns.single().text,
        )
    }

    @Test
    fun ignoresIncompleteLastCycle() {
        val starts = listOf(
            start,
            start.plusDays(28),
            start.plusDays(56),
            start.plusDays(84),
        )
        val days = buildList {
            starts.forEach { addAll(periodDays(it)) }
            // Appears in 2 complete cycles and 1 incomplete cycle after starts[3]
            add(CycleDay(date = starts[1].minusDays(2), pain = listOf(PainType.NAUSEA)))
            add(CycleDay(date = starts[2].minusDays(2), pain = listOf(PainType.NAUSEA)))
            add(CycleDay(date = starts[3].plusDays(10), pain = listOf(PainType.NAUSEA)))
            // Appears in all 3 complete cycles AND the incomplete cycle -> count stays 3 of 3
            for (i in 1..3) {
                add(CycleDay(date = starts[i].minusDays(1), moods = listOf(Mood.UNMOTIVATED)))
            }
            add(CycleDay(date = starts[3].plusDays(20), moods = listOf(Mood.UNMOTIVATED)))
        }

        val patterns = findSymptomPatterns(days, starts)

        assertEquals(1, patterns.size)
        assertEquals(
            "Low motivation: usually 1 day before your period (3 of 3 cycles)",
            patterns.single().text,
        )
    }

    @Test
    fun sortsByCycleCountAndCapsAtFiveWithEnumLabels() {
        val starts = listOf(
            start,
            start.plusDays(28),
            start.plusDays(56),
            start.plusDays(84),
            start.plusDays(112),
        )
        val days = buildList {
            starts.forEach { addAll(periodDays(it)) }
            for (i in 1..4) {
                add(
                    CycleDay(
                        date = starts[i].minusDays(2),
                        pain = listOf(PainType.BREAST_TENDERNESS, PainType.CRAMPS),
                        moods = listOf(Mood.TIRED),
                        symptoms = listOf(Symptom.CRAVINGS, Symptom.ACNE),
                    ),
                )
            }
            // Only 3 cycles for Bloating and Insomnia -> should drop below the 5 four-cycle patterns
            for (i in 1..3) {
                add(
                    CycleDay(
                        date = starts[i].minusDays(1),
                        pain = listOf(PainType.BLOATING),
                        symptoms = listOf(Symptom.INSOMNIA),
                    ),
                )
            }
        }

        val patterns = findSymptomPatterns(days, starts)

        assertEquals(5, patterns.size)
        assertEquals(
            listOf("Acne", "Breast tenderness", "Cramps", "Cravings", "Tired"),
            patterns.map { it.label },
        )
        assertTrue(patterns.all { it.cycleCount == 4 && it.totalCycles == 4 })
    }
}
