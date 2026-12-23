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

    @Test
    fun keepsExplicitFlowWhenAPeriodRangeWouldFillMedium() {
        val csv = """
            date,period,notes,temperature,period_start_date,period_end_date
            2024-04-01,spotting,"hello, world",98.6,2024-04-01,2024-04-03
            2024-04-02,light,second,97.0,2024-04-01,2024-04-03
            2024-04-10,light,first,98.6,,
            2024-04-10,heavy,second,96.0,,
        """.trimIndent()
        val result = FloImport.parse(csv)!!

        val first = day(result, "2024-04-01")
        assertEquals(BleedingIntensity.SPOTTING, first.bleeding)
        assertEquals("hello, world", first.note)
        assertEquals(37.0, first.temperature!!, 0.001)

        val second = day(result, "2024-04-02")
        assertEquals(BleedingIntensity.LIGHT, second.bleeding)
        assertEquals("second", second.note)
        assertEquals(36.11, second.temperature!!, 0.001)

        assertEquals(BleedingIntensity.MEDIUM, day(result, "2024-04-03").bleeding)
        assertNull(day(result, "2024-04-03").note)
        assertNull(day(result, "2024-04-03").temperature)

        val merged = day(result, "2024-04-10")
        assertEquals(BleedingIntensity.HEAVY, merged.bleeding)
        assertEquals("first\n\nsecond", merged.note)
        assertEquals(37.0, merged.temperature!!, 0.001)
    }

    @Test
    fun parsesBomCrlfQuotedCommasAndShortRows() {
        val csv = "\uFEFFdate,period,notes\r\n2024-05-01,light,\"hello, \"\"world\"\"\"\r\n\r\n2024-05-02,,ok\r\n2024-05-03,heavy\r\n"
        val result = FloImport.parse(csv)!!
        assertEquals("hello, \"world\"", day(result, "2024-05-01").note)
        assertEquals(BleedingIntensity.LIGHT, day(result, "2024-05-01").bleeding)
        assertEquals("ok", day(result, "2024-05-02").note)
        assertNull(day(result, "2024-05-02").bleeding)
        assertEquals(BleedingIntensity.HEAVY, day(result, "2024-05-03").bleeding)
        assertNull(day(result, "2024-05-03").note)
        assertEquals(3, result.days.size)
    }

    @Test
    fun periodEdgesCoverLeapDaysBoundariesAndReversals() {
        val raw = """
            {"operational_data":{
              "cycles":[
                {"period_start_date":"2024-02-27","period_end_date":"2024-03-02"},
                {"period_start_date":"2023-02-29","period_end_date":"2023-03-02"},
                {"period_start_date":"2024-03-05","period_end_date":"2024-03-01"},
                {"period_start_date":"2023-12-30","period_end_date":"2024-01-02"},
                {"period_start_date":"9999-12-01","period_end_date":"9999-12-31"}
              ],
              "symptoms":[{"date":"2024-02-29","symptom":"acne"},{"date":"2023-02-29","symptom":"acne"}],
              "notes":[{"date":"2024-02-29","text":"leap"},{"date":"2024-02-29","text":"still"}],
              "temperature":[
                {"date":"2024-02-29","value":36.5},
                {"date":"2024-02-29","value":98.6}
              ]
            }}
        """
        val result = FloImport.parse(raw)!!
        val leap = day(result, "2024-02-29")
        assertEquals(BleedingIntensity.MEDIUM, leap.bleeding)
        assertEquals(listOf(Symptom.ACNE), leap.symptoms)
        assertEquals("leap\n\nstill", leap.note)
        assertEquals(36.5, leap.temperature!!, 0.001)
        assertTrue(result.days.none { it.date.year == 2023 && it.date.monthValue == 2 })
        assertTrue(result.days.none { it.date == LocalDate.of(2024, 3, 4) })
        assertEquals(BleedingIntensity.MEDIUM, day(result, "2023-12-31").bleeding)
        assertEquals(BleedingIntensity.MEDIUM, day(result, "2024-01-01").bleeding)
        assertEquals(BleedingIntensity.MEDIUM, day(result, "9999-12-01").bleeding)
        assertEquals(BleedingIntensity.MEDIUM, day(result, "9999-12-31").bleeding)
        // bad leap start, reversed range, bad symptom date
        assertEquals(3, result.skippedEntries)
    }

    @Test
    fun noneOnlyMeansMucusInAMucusColumn() {
        val csv = """
            date,period,symptoms,mood,sex,discharge
            2024-07-01,none,None,nothing,none,
            2024-07-02,light,none,happy,none,none
            2024-07-03,,cramps;none,,,creamy
        """.trimIndent()
        val result = FloImport.parse(csv)!!
        assertEquals(
            listOf(
                CycleDay(
                    LocalDate.of(2024, 7, 2),
                    bleeding = BleedingIntensity.LIGHT,
                    moods = listOf(Mood.HAPPY),
                    mucus = MucusQuality.NOTHING,
                ),
                CycleDay(LocalDate.of(2024, 7, 3), pain = listOf(PainType.CRAMPS), mucus = MucusQuality.CREAMY),
            ),
            result.days,
        )
        assertEquals(0, result.skippedEntries)

        val json = """
            {"operational_data":{"point_events_v2":[
              {"date":"2024-07-01","category":"symptom","value":"none"},
              {"date":"2024-07-02","category":"cervical_mucus","value":"none"}
            ]}}
        """
        assertEquals(
            listOf(CycleDay(LocalDate.of(2024, 7, 2), mucus = MucusQuality.NOTHING)),
            FloImport.parse(json)!!.days,
        )
    }

    @Test
    fun temperatureBoundsStayInTheHumanRange() {
        val raw = """
            {"operational_data":{"temperature":[
              {"date":"2024-06-01","value":94.9},
              {"date":"2024-06-02","value":95.0},
              {"date":"2024-06-03","value":108.0},
              {"date":"2024-06-04","value":108.1},
              {"date":"2024-06-05","value":36.5,"unit":"C"},
              {"date":"2024-06-06","value":0,"unit":"C"},
              {"date":"2024-06-07","value":500},
              {"date":"2024-06-08","value":36.5},
              {"date":"2024-06-09","value":94.9,"unit":"F"},
              {"date":"2024-06-10","value":95,"unit":"C"},
              {"date":"2024-06-11","value":108.1,"unit":"F"},
              {"date":"2024-06-12","value":36.5,"unit":"F"}
            ]}}
        """
        val result = FloImport.parse(raw)!!
        assertEquals(35.0, day(result, "2024-06-02").temperature!!, 0.001)
        assertEquals(42.22, day(result, "2024-06-03").temperature!!, 0.001)
        assertEquals(36.5, day(result, "2024-06-05").temperature!!, 0.001)
        assertEquals(36.5, day(result, "2024-06-08").temperature!!, 0.001)
        listOf("2024-06-01", "2024-06-04", "2024-06-06", "2024-06-07", "2024-06-09", "2024-06-10", "2024-06-11", "2024-06-12")
            .forEach { date -> assertTrue(result.days.none { it.date == LocalDate.parse(date) }) }

        val csv = """
            date,temperature,symptoms
            2024-07-01,94.9,acne
            2024-07-02,95.0,acne
            2024-07-03,108.0,acne
            2024-07-04,108.1,acne
            2024-07-05,36.5,acne
            2024-07-06,0,acne
            2024-07-07,500,acne
        """.trimIndent()
        val fromCsv = FloImport.parse(csv)!!
        assertNull(day(fromCsv, "2024-07-01").temperature)
        assertEquals(35.0, day(fromCsv, "2024-07-02").temperature!!, 0.001)
        assertEquals(42.22, day(fromCsv, "2024-07-03").temperature!!, 0.001)
        assertNull(day(fromCsv, "2024-07-04").temperature)
        assertEquals(36.5, day(fromCsv, "2024-07-05").temperature!!, 0.001)
        assertNull(day(fromCsv, "2024-07-06").temperature)
        assertNull(day(fromCsv, "2024-07-07").temperature)
        assertEquals(4, fromCsv.skippedEntries)
    }

    @Test
    fun jsonPeriodKeepsAnEarlierSpottingMark() {
        val raw = """
            {"operational_data":{
              "symptoms":[{"date":"2024-04-01","symptom":"spotting"}],
              "cycles":[{"period_start_date":"2024-04-01","period_end_date":"2024-04-03"}]
            }}
        """
        val result = FloImport.parse(raw)!!
        assertEquals(BleedingIntensity.SPOTTING, day(result, "2024-04-01").bleeding)
        assertEquals(BleedingIntensity.MEDIUM, day(result, "2024-04-02").bleeding)
        assertEquals(BleedingIntensity.MEDIUM, day(result, "2024-04-03").bleeding)
    }

    @Test
    fun messyFilesDoNotThrow() {
        val samples = listOf(
            "",
            "\uFEFF",
            "\uFEFF\r\n",
            "{",
            "[]",
            "null",
            "date,notes\n\"unterminated",
            ",,,\n\n",
            "date,period,symptoms\nnot-a-date,yes,cramps\n",
            """{"operational_data":{"cycles":[{"period_start_date":"+999999999-12-31","period_end_date":"+999999999-12-31"}]}}""",
            """{"operational_data":{"temperature":[{"date":"2024-01-01","value":"NaN"},{"date":"2024-01-01","value":null}]}}""",
            """{"operational_data":{"cycles":[null,1,"x",{"period_start_date":5}],"symptoms":[1,"x",null]}}""",
            """{"operational_data":{"cycles":[{"period_start_date":"2024-03-05","period_end_date":"2024-03-01"}]}}""",
        )
        samples.forEach { sample ->
            FloImport.parse(sample)
            parseOtherAppExport(sample)
        }
    }
}
