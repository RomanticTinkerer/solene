package com.solene.app.data.importers

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.DesireLevel
import com.solene.app.domain.model.Exercise
import com.solene.app.domain.model.Medication
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.PeriodProduct
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TestResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** measurements.json from Clue's "Download my data", shaped like the published samples. */
private val MEASUREMENTS = """
[
  {"type":"period","id":"a1","date":"2024-04-28","value":{"option":"medium"}},
  {"type":"period","id":"a2","date":"2024-04-29","value":{"option":"very_heavy"}},
  {"type":"spotting","id":"a3","date":"2024-05-02","value":[{"option":"brown"}]},
  {"type":"pain","id":"a4","date":"2024-04-28","value":[{"option":"period_cramps","extent":{"severity":"mild"}},{"option":"ovulation"}]},
  {"type":"feelings","id":"a5","date":"2024-04-28","value":[{"option":"sad"},{"option":"sensitive"}]},
  {"type":"energy","id":"a6","date":"2024-04-28","value":[{"option":"exhausted"}]},
  {"type":"digestion","id":"a7","date":"2024-04-28","value":[{"option":"bloated"},{"option":"gassy"}]},
  {"type":"skin","id":"a8","date":"2024-04-28","value":[{"option":"acne"}]},
  {"type":"medication","id":"a9","date":"2024-04-28","value":[{"option":"painkillers"}]},
  {"type":"notes","id":"b1","date":"2024-04-28","value":{"text":"Started iron supplement"}},
  {"type":"tags","id":"b2","date":"2024-04-28","value":[{"option":"Long run"}]},
  {"type":"weight","id":"b3","date":"2024-04-28","value":{"kilograms":63.5}},
  {"type":"sex_life","id":"b4","date":"2024-05-10","value":[{"option":"protected"},{"option":"high_sex_drive"}]},
  {"type":"discharge","id":"b5","date":"2024-05-10","value":[{"option":"creamy"},{"option":"egg_white"}]},
  {"type":"tests","id":"b6","date":"2024-05-11","value":[{"option":"ovulation_positive"},{"option":"pregnancy_negative"}]},
  {"type":"appointments","id":"b7","date":"2024-05-11","value":[{"option":"ob_gyn"}]}
]
"""

/** The older .cluedata backup: one object per day under "data". */
private val CLUEDATA = """
{
  "data": [
    {"day":"2018-01-05T00:00:00Z","period":"heavy","pain":["cramps","headache"],"emotion":["happy"],"notes":"long day"},
    {"day":"2018-01-06T00:00:00Z","period":"light","collection_method":["tampon","pad"],"exercise":["running"]},
    {"day":"2018-01-20T00:00:00Z","sex":["unprotected"],"fluid":["sticky"],"party":["drinks"]}
  ],
  "settings": {"cycleLength": 28}
}
"""

private fun day(result: AppImport, date: String): CycleDay = result.days.single { it.date == LocalDate.parse(date) }

class ClueImportTest {

    @Test
    fun mapsMeasurementsExport() {
        val result = parseClueExport(MEASUREMENTS)!!
        assertEquals("Clue", result.source)
        assertEquals(
            listOf("2024-04-28", "2024-04-29", "2024-05-02", "2024-05-10", "2024-05-11").map(LocalDate::parse),
            result.days.map { it.date },
        )

        val first = day(result, "2024-04-28")
        assertEquals(BleedingIntensity.MEDIUM, first.bleeding)
        assertEquals(listOf(PainType.CRAMPS, PainType.BLOATING), first.pain)
        assertEquals(listOf(Mood.SAD, Mood.TIRED), first.moods)
        assertEquals(listOf(Symptom.ACNE), first.symptoms)
        assertEquals(listOf(Medication.PAIN_RELIEF), first.medication)
        assertEquals("Started iron supplement", first.note)
        assertEquals(listOf("Long run"), first.tags)

        assertEquals(BleedingIntensity.HEAVY, day(result, "2024-04-29").bleeding)
        assertEquals(BleedingIntensity.SPOTTING, day(result, "2024-05-02").bleeding)

        val sexDay = day(result, "2024-05-10")
        assertEquals(SexActivity.PROTECTED, sexDay.sex)
        assertEquals(DesireLevel.HIGH, sexDay.desire)
        assertEquals(MucusQuality.EGG_WHITE, sexDay.mucus)

        val tests = day(result, "2024-05-11")
        assertEquals(TestResult.POSITIVE, tests.ovulationTest)
        assertEquals(TestResult.NEGATIVE, tests.pregnancyTest)

        // ovulation pain, sensitive, gassy, weight, ob_gyn appointment
        assertEquals(5, result.skippedEntries)
    }

    @Test
    fun mapsOldCluedataBackup() {
        val result = parseClueExport(CLUEDATA)!!
        val first = day(result, "2018-01-05")
        assertEquals(BleedingIntensity.HEAVY, first.bleeding)
        assertEquals(listOf(PainType.CRAMPS, PainType.HEADACHE), first.pain)
        assertEquals(listOf(Mood.HAPPY), first.moods)
        assertEquals("long day", first.note)

        val second = day(result, "2018-01-06")
        assertEquals(BleedingIntensity.LIGHT, second.bleeding)
        assertEquals(listOf(PeriodProduct.TAMPON, PeriodProduct.PAD), second.periodProducts)
        assertEquals(listOf(Exercise.RUNNING), second.exercise)

        val third = day(result, "2018-01-20")
        assertEquals(SexActivity.UNPROTECTED, third.sex)
        assertEquals(MucusQuality.STICKY, third.mucus)
        assertEquals(1, result.skippedEntries) // party: drinks
    }

    @Test
    fun flowWinsOverSpottingAndUnprotectedWinsOverProtected() {
        val raw = """
            [
              {"type":"period","date":"2024-01-01","value":{"option":"light"}},
              {"type":"spotting","date":"2024-01-01","value":[{"option":"red"}]},
              {"type":"sex_life","date":"2024-01-02","value":[{"option":"unprotected"},{"option":"protected"}]}
            ]
        """
        val result = parseClueExport(raw)!!
        assertEquals(BleedingIntensity.LIGHT, day(result, "2024-01-01").bleeding)
        assertEquals(SexActivity.UNPROTECTED, day(result, "2024-01-02").sex)
    }

    @Test
    fun matchesOptionSpellingsLoosely() {
        val raw = """[
            {"type":"Pain","date":"2024-01-01","value":[{"option":"Tender Breasts"},{"option":"lower-back"}]},
            {"type":"mind","date":"2024-01-01","value":[{"option":"stressed"},{"option":"calm"}]},
            {"type":"ovulation_test","date":"2024-01-01","value":{"option":"negative"}},
            {"type":"craving","date":"2024-01-01","value":[{"option":"salty"}]},
            {"type":"sleep_quality","date":"2024-01-01","value":[{"option":"night_sweats"}]}
        ]"""
        val d = parseClueExport(raw)!!.days.single()
        assertEquals(listOf(PainType.BREAST_TENDERNESS, PainType.BACKACHE), d.pain)
        assertEquals(listOf(Mood.ANXIOUS, Mood.CALM), d.moods)
        assertEquals(TestResult.NEGATIVE, d.ovulationTest)
        assertEquals(listOf(Symptom.CRAVINGS, Symptom.NIGHT_SWEATS), d.symptoms)
    }

    @Test
    fun badRecordsAreSkippedNotFatal() {
        val raw = """[
            {"type":"period","date":"someday","value":{"option":"heavy"}},
            {"type":"period","date":"2024-01-01","value":{"option":"rainbow"}},
            42,
            {"type":"period","date":"2024-01-02","value":{"option":"heavy"}},
            {"type":"period","date":"2024-01-03","value":null,"brandNewKey":true}
        ]"""
        val result = parseClueExport(raw)!!
        assertEquals(listOf(LocalDate.of(2024, 1, 2)), result.days.map { it.date })
        assertEquals(3, result.skippedEntries)
    }

    @Test
    fun acceptsMeasurementsWrappedInAnObject() {
        val raw = """{"measurements":[{"type":"period","date":"2024-01-01","value":{"option":"heavy"}}]}"""
        assertEquals(1, parseClueExport(raw)!!.days.size)
    }

    @Test
    fun rejectsFilesThatAreNotClueExports() {
        assertNull(parseClueExport(""))
        assertNull(parseClueExport("[]"))
        assertNull(parseClueExport("{\"data\":[]}"))
        assertNull(parseClueExport("not json at all"))
        assertNull(parseClueExport("""{"app":"Solene","cycle_days":[{"date":"2024-01-01","bleeding":"HEAVY"}]}"""))
        assertNull(parseClueExport("""[{"name":"x"}]"""))
        assertNull(parseClueExport("date,bleeding.value\n2024-01-01,1\n"))
    }
}
