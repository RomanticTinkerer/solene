package com.solene.app.ui.settings

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixOpening
import com.solene.app.domain.model.CervixPosition
import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.DesireLevel
import com.solene.app.domain.model.Exercise
import com.solene.app.domain.model.Medication
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.PeriodProduct
import com.solene.app.domain.model.PregnancySymptom
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TestResult
import com.solene.app.testutil.parseCsv
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class CsvExportTest {

    @Test
    fun csvExportPinsFullHeaderAndColumnOrder() {
        val header = buildCsvExport(emptyList(), emptyList()).lineSequence().first()
        assertEquals(
            "date,cycle_day,bleeding,bleeding_excluded,temperature,temperature_excluded,mucus,cervix,mood,pain,desire,note,tags,sex,ovulation_test,pregnancy_test,symptoms,medication,period_products,exercise,pregnancy_symptoms,period_started",
            header,
        )
    }

    @Test
    fun csvExportCoversEveryFieldAndMatchesJsonEnumSpellings() {
        val days = allEnumCycleDays()
        val csv = parseCsv(buildCsvExport(days, emptyList()))
        val jsonDays = Json.parseToJsonElement(
            buildJsonExport(days, emptyList(), LocalDate.of(2026, 4, 10), "1.0.0"),
        ).jsonObject["cycle_days"]!!.jsonArray

        assertEquals(22, csv.headers.size)
        assertEquals(days.size, csv.rows.size)

        days.forEachIndexed { idx, day ->
            val row = csv.rows[idx]
            val jsonObj = jsonDays[idx].jsonObject
            assertEquals(day.date.toString(), row["date"])
            assertEquals(day.cycleDayNumber.toString(), row["cycle_day"])
            assertEquals(jsonObj["bleeding"]!!.jsonPrimitive.content, row["bleeding"])
            assertEquals("true", row["bleeding_excluded"])
            assertEquals("true", row["period_started"])
            assertEquals(day.temperature.toString(), row["temperature"])
            assertEquals("true", row["temperature_excluded"])
            assertEquals(jsonObj["mucus"]!!.jsonPrimitive.content, row["mucus"])

            val cervixObj = jsonObj["cervix"]!!.jsonObject
            val expectedCervix = listOf("opening", "firmness", "position")
                .joinToString("/") { cervixObj[it]!!.jsonPrimitive.content }
            assertEquals(expectedCervix, row["cervix"])

            assertEquals(jsonStrings(jsonObj["mood"]), row["mood"]?.split(';'))
            assertEquals(jsonStrings(jsonObj["pain"]), row["pain"]?.split(';'))
            assertEquals(jsonObj["desire"]!!.jsonPrimitive.content, row["desire"])
            assertEquals(day.note, row["note"])
            assertEquals(jsonStrings(jsonObj["tags"]), row["tags"]?.split(';'))
            assertEquals(jsonObj["sex"]!!.jsonPrimitive.content, row["sex"])
            assertEquals(jsonObj["ovulation_test"]!!.jsonPrimitive.content, row["ovulation_test"])
            assertEquals(jsonObj["pregnancy_test"]!!.jsonPrimitive.content, row["pregnancy_test"])
            assertEquals(jsonStrings(jsonObj["symptoms"]), row["symptoms"]?.split(';'))
            assertEquals(jsonStrings(jsonObj["medication"]), row["medication"]?.split(';'))
            assertEquals(jsonStrings(jsonObj["period_products"]), row["period_products"]?.split(';'))
            assertEquals(jsonStrings(jsonObj["exercise"]), row["exercise"]?.split(';'))
            assertEquals(jsonStrings(jsonObj["pregnancy_symptoms"]), row["pregnancy_symptoms"]?.split(';'))
        }

        // Verify every constant of every enum appears in both CSV and JSON with identical spelling.
        fun <E : Enum<E>> assertAllConstantsExported(
            entries: List<E>,
            csvValues: (Map<String, String>) -> List<String>,
        ) {
            val exported = csv.rows.flatMap(csvValues).toSet()
            val expected = entries.map { it.name.lowercase(Locale.ROOT) }.toSet()
            assertEquals(expected, exported)
        }

        assertAllConstantsExported(BleedingIntensity.entries) { listOf(it["bleeding"]!!) }
        assertAllConstantsExported(PeriodProduct.entries) { it["period_products"]!!.split(';') }
        assertAllConstantsExported(MucusQuality.entries) { listOf(it["mucus"]!!) }
        assertAllConstantsExported(CervixOpening.entries) { listOf(it["cervix"]!!.split('/')[0]) }
        assertAllConstantsExported(CervixFirmness.entries) { listOf(it["cervix"]!!.split('/')[1]) }
        assertAllConstantsExported(CervixPosition.entries) { listOf(it["cervix"]!!.split('/')[2]) }
        assertAllConstantsExported(Mood.entries) { it["mood"]!!.split(';') }
        assertAllConstantsExported(PainType.entries) { it["pain"]!!.split(';') }
        assertAllConstantsExported(Symptom.entries) { it["symptoms"]!!.split(';') }
        assertAllConstantsExported(Medication.entries) { it["medication"]!!.split(';') }
        assertAllConstantsExported(Exercise.entries) { it["exercise"]!!.split(';') }
        assertAllConstantsExported(PregnancySymptom.entries) { it["pregnancy_symptoms"]!!.split(';') }
        assertAllConstantsExported(DesireLevel.entries) { listOf(it["desire"]!!) }
        assertAllConstantsExported(SexActivity.entries) { listOf(it["sex"]!!) }
        assertAllConstantsExported(TestResult.entries) { listOf(it["ovulation_test"]!!) }
        assertAllConstantsExported(TestResult.entries) { listOf(it["pregnancy_test"]!!) }
    }

    @Test
    fun csvExportFormatsPartialCervixAndLeavesFalseFlagsBlank() {
        val day = CycleDay(
            date = LocalDate.of(2026, 4, 15),
            cervix = CervixState(firmness = CervixFirmness.SOFT, position = CervixPosition.HIGH),
        )
        val row = parseCsv(buildCsvExport(listOf(day), emptyList())).rows.single()
        assertEquals("/soft/high", row["cervix"])
        assertEquals("", row["bleeding_excluded"])
        assertEquals("", row["temperature_excluded"])
        assertTrue(row["note"].orEmpty().isEmpty())
    }

    private fun jsonStrings(element: kotlinx.serialization.json.JsonElement?): List<String> =
        element!!.jsonArray.map { it.jsonPrimitive.content }
}
