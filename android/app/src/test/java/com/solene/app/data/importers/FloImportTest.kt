package com.solene.app.data.importers

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.Symptom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

private val FLO_JSON = """
{
  "operational_data": {
    "cycles": [
      {"period_start_date": "2024-03-01", "period_end_date": "2024-03-05"},
      {"period_start_date": "not-a-date", "period_end_date": "2024-04-02"},
      {"period_start_date": "2024-05-01", "period_end_date": "2024-06-15"},
      {"period_start_date": "2024-07-01", "period_end_date": "2024-07-31"},
      {"period_start_date": "2024-08-01", "period_end_date": "2024-09-01"}
    ],
    "point_events_v2": [
      {"date": "2024-03-02", "category": "symptoms", "value": "cramps"},
      {"date": "2024-03-10", "category": "mood", "value": "happy"}
    ],
    "symptoms": [
      {"date": "2024-03-02", "symptom": "bloating"},
      {"date": "2024-03-04", "symptom": "travel day"},
      {"date": "nope", "symptom": "acne"}
    ],
    "moods": [{"date": "2024-03-03", "mood": "anxious"}],
    "notes": [{"date": "2024-03-03", "text": "rough morning"}],
    "sex": [{"date": "2024-03-10", "protected": false}],
    "discharge": [{"date": "2024-03-12", "type": "egg white"}],
    "temperature": [
      {"date": "2024-03-12", "value": 98.6},
      {"date": "2024-03-13", "value": 36.6, "unit": "C"},
      {"date": "2024-03-14", "value": 97.0, "unit": "F"}
    ],
    "weight": [{"date": "2024-03-12", "value": 60.2}]
  }
}
"""

private fun day(result: AppImport, date: String): CycleDay = result.days.single { it.date == LocalDate.parse(date) }

class FloImportTest {

    @Test
    fun parsesOperationalDataCyclesAndEvents() {
        val result = FloImport.parse(FLO_JSON)!!
        assertEquals("Flo", result.source)
        assertEquals(40, result.days.size)
        assertTrue(result.days.none { it.date.monthValue == 5 || it.date.monthValue == 6 || it.date.monthValue == 8 || it.date.monthValue == 9 })

        val second = day(result, "2024-03-02")
        assertEquals(BleedingIntensity.MEDIUM, second.bleeding)
        assertEquals(listOf(PainType.CRAMPS, PainType.BLOATING), second.pain)

        val third = day(result, "2024-03-03")
        assertEquals(listOf(Mood.ANXIOUS), third.moods)
        assertEquals("rough morning", third.note)

        assertEquals(listOf("travel day"), day(result, "2024-03-04").tags)

        val sexDay = day(result, "2024-03-10")
        assertEquals(listOf(Mood.HAPPY), sexDay.moods)
        assertEquals(SexActivity.UNPROTECTED, sexDay.sex)

        val fertile = day(result, "2024-03-12")
        assertEquals(MucusQuality.EGG_WHITE, fertile.mucus)
        assertEquals(37.0, fertile.temperature!!, 0.001)
        assertEquals(36.6, day(result, "2024-03-13").temperature!!, 0.001)
        assertEquals(36.11, day(result, "2024-03-14").temperature!!, 0.001)

        assertEquals(BleedingIntensity.MEDIUM, day(result, "2024-07-01").bleeding)
        assertEquals(BleedingIntensity.MEDIUM, day(result, "2024-07-31").bleeding)
        // bad date, 45-day range, 32-day range, invalid symptom date, weight
        assertEquals(5, result.skippedEntries)
    }

    @Test
    fun parsesTopLevelCycles() {
        val result = FloImport.parse(
            """{"cycles":[{"period_start_date":"2024-06-01","period_end_date":"2024-06-02"}]}""",
        )!!
        assertEquals("Flo", result.source)
        assertEquals(
            listOf(LocalDate.parse("2024-06-01"), LocalDate.parse("2024-06-02")),
            result.days.map { it.date },
        )
        assertEquals(BleedingIntensity.MEDIUM, result.days[0].bleeding)
        assertEquals(0, result.skippedEntries)
    }

    @Test
    fun parsesFloCsv() {
        val csv = """
            date,period,symptoms,mood,notes,temperature
            2024-02-01,yes,cramps;headache,sad,first day,98.6
            2024-02-02,light,acne,tired,,36.6
            bogus,yes,cramps,happy,note,36.5
        """.trimIndent()
        val result = FloImport.parse(csv)!!
        assertEquals("Flo", result.source)
        assertEquals(2, result.days.size)

        val first = day(result, "2024-02-01")
        assertEquals(BleedingIntensity.MEDIUM, first.bleeding)
        assertEquals(listOf(PainType.CRAMPS, PainType.HEADACHE), first.pain)
        assertEquals(listOf(Mood.SAD), first.moods)
        assertEquals("first day", first.note)
        assertEquals(37.0, first.temperature!!, 0.001)

        val second = day(result, "2024-02-02")
        assertEquals(BleedingIntensity.LIGHT, second.bleeding)
        assertEquals(listOf(Symptom.ACNE), second.symptoms)
        assertEquals(listOf(Mood.TIRED), second.moods)
        assertEquals(36.6, second.temperature!!, 0.001)
        assertEquals(1, result.skippedEntries)
    }

    @Test
    fun nonFloFilesReturnNull() {
        assertNull(FloImport.parse("""{"app":"Solene","cycle_days":[]}"""))
        assertNull(FloImport.parse("""[{"type":"period","date":"2024-01-01","value":{"option":"heavy"}}]"""))
        assertNull(FloImport.parse("hello"))
        assertNull(FloImport.parse("Date,Period\n2024-01-01,yes\n"))
        assertNull(FloImport.parse(""))
    }

    @Test
    fun skipsInvalidDates() {
        val raw = """
            {"operational_data":{
              "cycles":[{"period_start_date":"2024-02-30","period_end_date":"2024-03-02"}],
              "symptoms":[
                {"date":"2024-13-01","symptom":"acne"},
                {"date":"2024-04-01","symptom":"acne"}
              ]
            }}
        """
        val result = FloImport.parse(raw)!!
        assertEquals(listOf(LocalDate.parse("2024-04-01")), result.days.map { it.date })
        assertEquals(listOf(Symptom.ACNE), result.days.single().symptoms)
        assertEquals(2, result.skippedEntries)
    }
}
