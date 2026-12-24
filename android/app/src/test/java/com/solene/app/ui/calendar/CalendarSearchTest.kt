package com.solene.app.ui.calendar

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Exercise
import com.solene.app.domain.model.Medication
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.PregnancySymptom
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.TestResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CalendarSearchTest {

    @Test
    fun textMatchesNotesTagsAndLabelsIgnoringCase() {
        val days = listOf(
            day(LocalDate.of(2026, 12, 1), note = "Felt like a headache"),
            day(LocalDate.of(2026, 12, 2), tags = listOf("Travel")),
            day(LocalDate.of(2026, 12, 3), symptoms = listOf(Symptom.BRAIN_FOG)),
            day(LocalDate.of(2026, 12, 4), pain = listOf(PainType.CRAMPS)),
            day(LocalDate.of(2026, 12, 5), moods = listOf(Mood.UNMOTIVATED)),
            day(LocalDate.of(2026, 12, 6), bleeding = BleedingIntensity.SPOTTING),
            day(
                LocalDate.of(2026, 12, 7),
                mucus = MucusQuality.EGG_WHITE,
                cervix = CervixState(firmness = CervixFirmness.SOFT),
            ),
            day(LocalDate.of(2026, 12, 8), ovulationTest = TestResult.POSITIVE),
            day(
                LocalDate.of(2026, 12, 9),
                medication = listOf(Medication.PAIN_RELIEF),
                exercise = listOf(Exercise.YOGA),
                temperature = 36.5,
            ),
        )

        assertEquals(listOf(LocalDate.of(2026, 12, 1)), dates(days, "HEADACHE"))
        assertTrue(searchCalendarDays(days, "HEADACHE").single().summary.contains("headache", ignoreCase = true))
        assertEquals(listOf(LocalDate.of(2026, 12, 2)), dates(days, "travel"))
        assertEquals(listOf(LocalDate.of(2026, 12, 3)), dates(days, "brain fog"))
        assertEquals(listOf(LocalDate.of(2026, 12, 4)), dates(days, "cramps"))
        assertEquals(listOf(LocalDate.of(2026, 12, 5)), dates(days, "low motivation"))
        assertEquals(listOf(LocalDate.of(2026, 12, 6)), dates(days, "spotting"))
        assertEquals(listOf(LocalDate.of(2026, 12, 7)), dates(days, "egg white"))
        assertEquals(listOf(LocalDate.of(2026, 12, 7)), dates(days, "soft"))
        assertEquals(listOf(LocalDate.of(2026, 12, 8)), dates(days, "positive"))
        assertEquals(listOf(LocalDate.of(2026, 12, 9)), dates(days, "yoga"))
        assertEquals(listOf(LocalDate.of(2026, 12, 9)), dates(days, "pain relief"))
        assertEquals(listOf(LocalDate.of(2026, 12, 9)), dates(days, "36.5"))
        assertTrue(dates(days, "nope").isEmpty())
    }

    @Test
    fun filtersMatchTheLoggedCategory() {
        val note = day(LocalDate.of(2026, 1, 1), note = "hi")
        val bleed = day(LocalDate.of(2026, 1, 2), bleeding = BleedingIntensity.LIGHT)
        val temp = day(LocalDate.of(2026, 1, 3), temperature = 36.55)
        val symptom = day(LocalDate.of(2026, 1, 4), symptoms = listOf(Symptom.ACNE))
        val pain = day(LocalDate.of(2026, 1, 5), pain = listOf(PainType.HEADACHE))
        val mood = day(LocalDate.of(2026, 1, 6), moods = listOf(Mood.CALM))
        val test = day(LocalDate.of(2026, 1, 7), pregnancyTest = TestResult.NEGATIVE)
        val blankNote = day(LocalDate.of(2026, 1, 8), note = "  ")
        val days = listOf(note, bleed, temp, symptom, pain, mood, test, blankNote)

        assertEquals(listOf(note.date), dates(days, filters = setOf(CalendarSearchFilter.NOTES)))
        assertEquals(listOf(bleed.date), dates(days, filters = setOf(CalendarSearchFilter.BLEEDING)))
        assertEquals(listOf(temp.date), dates(days, filters = setOf(CalendarSearchFilter.TEMPERATURE)))
        assertTrue(searchCalendarDays(days, filters = setOf(CalendarSearchFilter.TEMPERATURE)).single().summary.contains("36.55"))
        assertEquals(listOf(symptom.date), dates(days, filters = setOf(CalendarSearchFilter.SYMPTOMS)))
        assertEquals(listOf(pain.date), dates(days, filters = setOf(CalendarSearchFilter.PAIN)))
        assertEquals(listOf(mood.date), dates(days, filters = setOf(CalendarSearchFilter.MOODS)))
        assertEquals(listOf(test.date), dates(days, filters = setOf(CalendarSearchFilter.TESTS)))
        assertEquals(
            listOf(mood.date, pain.date),
            dates(days, filters = setOf(CalendarSearchFilter.PAIN, CalendarSearchFilter.MOODS)),
        )
    }

    @Test
    fun pregnancySymptomsCountAsSymptoms() {
        val day = CycleDay(LocalDate.of(2026, 1, 4), pregnancySymptoms = listOf(PregnancySymptom.FETAL_MOVEMENT))
        assertEquals(listOf(day.date), dates(listOf(day), filters = setOf(CalendarSearchFilter.SYMPTOMS)))
        assertEquals("Fetal movement", searchCalendarDays(listOf(day), "movement").single().summary)
    }

    @Test
    fun queryAndFiltersBothHaveToMatch() {
        val both = day(LocalDate.of(2026, 3, 2), note = "happy walk", bleeding = BleedingIntensity.MEDIUM)
        val textOnly = day(LocalDate.of(2026, 3, 3), note = "happy")
        val filterOnly = day(LocalDate.of(2026, 3, 1), bleeding = BleedingIntensity.HEAVY, note = "tired")
        val pain = day(LocalDate.of(2026, 4, 2), pain = listOf(PainType.HEADACHE))
        val moodNote = day(LocalDate.of(2026, 4, 4), moods = listOf(Mood.SAD), note = "headache at lunch")
        val tempNote = day(LocalDate.of(2026, 4, 3), temperature = 36.6, note = "headache from heat")
        val days = listOf(filterOnly, both, textOnly, pain, tempNote, moodNote)

        assertEquals(
            listOf(both.date),
            dates(days, query = "Happy", filters = setOf(CalendarSearchFilter.BLEEDING)),
        )
        assertEquals(
            listOf(moodNote.date, pain.date),
            dates(days, query = "headache", filters = setOf(CalendarSearchFilter.PAIN, CalendarSearchFilter.MOODS)),
        )
    }

    @Test
    fun resultsAreNewestFirst() {
        val days = listOf(
            day(LocalDate.of(2026, 11, 30), note = "cramps"),
            day(LocalDate.of(2026, 12, 8), note = "cramps again"),
            day(LocalDate.of(2026, 12, 1), tags = listOf("cramps")),
        )
        assertEquals(
            listOf(LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 11, 30)),
            dates(days, "cramps"),
        )
    }

    @Test
    fun emptyQueryAndFiltersReturnEveryDayNewestFirst() {
        val older = day(LocalDate.of(2026, 5, 2), note = "a")
        val newer = day(LocalDate.of(2026, 6, 9), symptoms = listOf(Symptom.ACNE))
        val days = listOf(older, newer)

        assertEquals(listOf(newer.date, older.date), dates(days))
        assertEquals(listOf(newer.date, older.date), dates(days, query = "   "))
        assertEquals(listOf(newer.date, older.date), dates(days, filters = emptySet()))
        assertTrue(searchCalendarDays(days).all { it.summary.isNotBlank() })
        assertTrue(searchCalendarDays(days).first().summary.contains("Acne"))
    }

    @Test
    fun emptyDaysBlankQueriesAndLiteralSymbols() {
        assertTrue(searchCalendarDays(emptyList()).isEmpty())
        assertTrue(searchCalendarDays(emptyList(), query = "[").isEmpty())

        val empty = CycleDay(LocalDate.of(2026, 1, 1))
        val blank = day(LocalDate.of(2026, 1, 2), note = " \n ")
        val real = day(LocalDate.of(2026, 1, 3), note = "hi")
        assertEquals(listOf(real.date), dates(listOf(empty, blank, real)))
        assertEquals(listOf(real.date), dates(listOf(empty, blank, real), query = "   "))
        assertFalse(empty.hasData())
        assertFalse(blank.hasData())

        val symbols = day(LocalDate.of(2026, 2, 2), note = "see [a] (b) *c \\d")
        val plain = day(LocalDate.of(2026, 2, 3), note = "nothing special")
        assertEquals(listOf(symbols.date), dates(listOf(symbols, plain), "["))
        assertEquals(listOf(symbols.date), dates(listOf(symbols, plain), "(b)"))
        assertEquals(listOf(symbols.date), dates(listOf(symbols, plain), "*c"))
        assertEquals(listOf(symbols.date), dates(listOf(symbols, plain), "\\d"))
        assertTrue(dates(listOf(plain), "*").isEmpty())
        assertTrue(dates(listOf(plain), "[").isEmpty())
        assertTrue(dates(listOf(plain), "(").isEmpty())
        assertTrue(dates(listOf(plain), "\\").isEmpty())
    }

    @Test
    fun multilineEmojiAndLongNotesKeepTheMatch() {
        val wrapped = day(LocalDate.of(2026, 3, 3), note = "cramps\nin the morning")
        assertEquals(listOf(wrapped.date), dates(listOf(wrapped), "cramps in"))
        assertTrue(searchCalendarDays(listOf(wrapped), "cramps in").single().summary.contains("cramps in"))

        val emoji = day(LocalDate.of(2026, 3, 4), note = "cramps 😊 today")
        assertEquals(listOf(emoji.date), dates(listOf(emoji), "😊"))
        assertTrue(searchCalendarDays(listOf(emoji), "😊").single().summary.contains("😊"))

        val start = day(LocalDate.of(2026, 3, 5), note = "STARTTOKEN " + "x".repeat(500))
        val middle = day(LocalDate.of(2026, 3, 6), note = "a".repeat(240) + " MIDDLETOKEN " + "b".repeat(240))
        val end = day(LocalDate.of(2026, 3, 7), note = "y".repeat(500) + " ENDTOKEN")
        assertTrue(searchCalendarDays(listOf(start), "STARTTOKEN").single().summary.contains("STARTTOKEN"))
        assertTrue(searchCalendarDays(listOf(middle), "MIDDLETOKEN").single().summary.contains("MIDDLETOKEN"))
        assertTrue(searchCalendarDays(listOf(end), "ENDTOKEN").single().summary.contains("ENDTOKEN"))
    }

    @Test
    fun temperatureSearchMatchesTheReadingNotALongerNumber() {
        val exact = day(LocalDate.of(2026, 4, 1), temperature = 36.5)
        val alsoExact = day(LocalDate.of(2026, 4, 2), temperature = 36.50)
        val finer = day(LocalDate.of(2026, 4, 3), temperature = 36.55)
        val noted = day(LocalDate.of(2026, 4, 4), note = "temp looked like 36.55 today")
        val days = listOf(exact, alsoExact, finer, noted)

        // The note says 36.55, so a text search for 36.5 still hits it. The 36.55 reading does not.
        assertEquals(listOf(noted.date, alsoExact.date, exact.date), dates(days, "36.5"))
        assertEquals(listOf(alsoExact.date, exact.date), dates(days, "36.50"))
        assertEquals(listOf(alsoExact.date, exact.date), dates(days, "36,5"))
        assertEquals(listOf(noted.date, finer.date), dates(days, "36.55"))
        assertEquals(listOf(finer.date), dates(listOf(exact, alsoExact, finer), "36.55"))
        assertEquals(
            listOf(noted.date, alsoExact.date, exact.date),
            dates(days, "36.5", setOf(CalendarSearchFilter.TEMPERATURE, CalendarSearchFilter.NOTES)),
        )
    }

    @Test
    fun fahrenheitSearchMatchesTheConvertedReading() {
        val exact = day(LocalDate.of(2026, 4, 1), temperature = 36.5)
        val hits = searchCalendarDays(listOf(exact), "97.7", temperatureUnit = TemperatureUnit.FAHRENHEIT)
        assertEquals(listOf(exact.date), hits.map { it.day.date })
        assertTrue(hits.single().summary.contains("97.7"))
        assertTrue(hits.single().summary.contains("°F"))
        assertTrue(searchCalendarDays(listOf(exact), "36.5", temperatureUnit = TemperatureUnit.FAHRENHEIT).isEmpty())
        assertEquals(
            listOf(exact.date),
            searchCalendarDays(listOf(exact), "97,7", temperatureUnit = TemperatureUnit.FAHRENHEIT).map { it.day.date },
        )
    }

    private fun dates(
        days: List<CycleDay>,
        query: String = "",
        filters: Set<CalendarSearchFilter> = emptySet(),
    ): List<LocalDate> = searchCalendarDays(days, query, filters).map { it.day.date }

    private fun day(
        date: LocalDate,
        note: String? = null,
        tags: List<String> = emptyList(),
        symptoms: List<Symptom> = emptyList(),
        pain: List<PainType> = emptyList(),
        moods: List<Mood> = emptyList(),
        bleeding: BleedingIntensity? = null,
        temperature: Double? = null,
        medication: List<Medication> = emptyList(),
        exercise: List<Exercise> = emptyList(),
        mucus: MucusQuality? = null,
        cervix: CervixState? = null,
        ovulationTest: TestResult? = null,
        pregnancyTest: TestResult? = null,
    ) = CycleDay(
        date = date,
        note = note,
        tags = tags,
        symptoms = symptoms,
        pain = pain,
        moods = moods,
        bleeding = bleeding,
        temperature = temperature,
        medication = medication,
        exercise = exercise,
        mucus = mucus,
        cervix = cervix,
        ovulationTest = ovulationTest,
        pregnancyTest = pregnancyTest,
    )
}
