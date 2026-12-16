package com.solene.app.data.importers

import com.solene.app.domain.model.CycleDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class AppImportTest {

    private fun import(days: Int, skipped: Int, source: String = "drip") =
        AppImport(source, List(days) { CycleDay(LocalDate.of(2024, 1, 1).plusDays(it.toLong())) }, skipped)

    @Test
    fun detectsFormatFromContent() {
        assertEquals("drip", parseOtherAppExport("date,bleeding.value,bleeding.exclude\n2024-01-01,2,false\n")?.source)
        assertEquals(
            "Clue",
            parseOtherAppExport("""[{"type":"period","date":"2024-01-01","value":{"option":"heavy"}}]""")?.source,
        )
        assertEquals("Clue", parseOtherAppExport("""{"data":[{"day":"2018-01-05T00:00:00Z","period":"heavy"}]}""")?.source)
        assertEquals(
            "Flo",
            parseOtherAppExport("""{"operational_data":{"cycles":[{"period_start_date":"2024-01-01","period_end_date":"2024-01-02"}]}}""")?.source,
        )
    }

    @Test
    fun unknownFilesAreNotDetected() {
        assertNull(parseOtherAppExport(""))
        assertNull(parseOtherAppExport("hello"))
        assertNull(parseOtherAppExport("""{"app":"Solene","cycle_days":[]}"""))
        assertNull(parseOtherAppExport("Date,Period\n2024-01-01,yes\n"))
    }

    @Test
    fun clueDripAndFloDoNotClaimEachOther() {
        val drip = "date,bleeding.value,temperature.value\n2024-01-01,2,36.5\n"
        val clue = """[{"type":"period","date":"2024-01-01","value":{"option":"heavy"}}]"""
        val clueData = """{"data":[{"day":"2018-01-05T00:00:00Z","period":"heavy"}]}"""
        val floJson = """{"operational_data":{"cycles":[{"period_start_date":"2024-01-01","period_end_date":"2024-01-02"}]}}"""
        val floCsv = "date,period,symptoms\n2024-01-01,heavy,cramps\n"

        assertEquals("drip", parseOtherAppExport(drip)?.source)
        assertEquals("drip", parseOtherAppExport("\uFEFF$drip")?.source)
        assertEquals("Clue", parseOtherAppExport(clue)?.source)
        assertEquals("Clue", parseOtherAppExport("\uFEFF$clue")?.source)
        assertEquals("Clue", parseOtherAppExport(clueData)?.source)
        assertEquals("Flo", parseOtherAppExport(floJson)?.source)
        assertEquals("Flo", parseOtherAppExport("\uFEFF$floJson")?.source)
        assertEquals("Flo", parseOtherAppExport(floCsv)?.source)
        assertEquals("Flo", parseOtherAppExport(floCsv.replace("\n", "\r\n"))?.source)

        assertNull(FloImport.parse(drip))
        assertNull(FloImport.parse(clue))
        assertNull(FloImport.parse(clueData))
        assertNull(parseDripCsv(floCsv))
        assertNull(parseDripCsv(floJson))
        assertNull(parseDripCsv(clue))
        assertNull(parseClueExport(floJson))
        assertNull(parseClueExport(floCsv))
        assertNull(parseClueExport(drip))
    }

    @Test
    fun promptNamesTheAppAndDayCount() {
        assertEquals("Import 412 days from drip? Days you already logged are kept.", appImportPrompt(import(412, 0)))
        assertEquals("Import 1 day from Clue? Days you already logged are kept.", appImportPrompt(import(1, 0, "Clue")))
    }

    @Test
    fun resultCountsImportedSkippedAndKeptDays() {
        assertEquals(
            "Imported 412 days. 37 entries couldn't be matched and were skipped.",
            appImportResult(412, import(412, 37)),
        )
        assertEquals("Imported 3 days.", appImportResult(3, import(3, 0)))
        assertEquals(
            "Imported 1 day. 1 entry couldn't be matched and was skipped. 2 days you already logged were kept.",
            appImportResult(1, import(3, 1)),
        )
        assertEquals("Imported 0 days. 1 day you already logged was kept.", appImportResult(0, import(1, 0)))
    }
}
