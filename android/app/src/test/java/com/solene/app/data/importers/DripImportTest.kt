package com.solene.app.data.importers

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixOpening
import com.solene.app.domain.model.CervixPosition
import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.DesireLevel
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.SexActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** The header drip 1.x writes (schema 4, export-to-csv.js), in its own column order. */
private const val DRIP_HEADER =
    "date,temperature.value,temperature.exclude,temperature.time,temperature.note,bleeding.value," +
        "bleeding.exclude,mucus.feeling,mucus.texture,mucus.value,mucus.exclude,cervix.opening," +
        "cervix.firmness,cervix.position,cervix.exclude,note.value,desire.value,sex.solo,sex.partner," +
        "sex.condom,sex.pill,sex.iud,sex.patch,sex.ring,sex.implant,sex.diaphragm,sex.none,sex.other," +
        "sex.note,pain.cramps,pain.ovulationPain,pain.headache,pain.backache,pain.nausea," +
        "pain.tenderBreasts,pain.migraine,pain.other,pain.note,mood.happy,mood.sad,mood.stressed," +
        "mood.balanced,mood.fine,mood.anxious,mood.energetic,mood.fatigue,mood.angry,mood.other,mood.note"

private val columns = DRIP_HEADER.split(',')

/** One CSV line in drip's column order; columns not given stay empty, as drip writes them. */
private fun row(date: String, vararg cells: Pair<String, String>): String {
    val values = cells.toMap()
    require(values.keys.all { it in columns }) { "unknown column in ${values.keys}" }
    return columns.joinToString(",") { if (it == "date") date else values[it].orEmpty() }
}

private fun csv(vararg rows: String) = (listOf(DRIP_HEADER) + rows).joinToString("\n")

private fun single(vararg cells: Pair<String, String>): CycleDay =
    parseDripCsv(csv(row("2024-03-01", *cells)))!!.days.single()

class DripImportTest {

    @Test
    fun mapsBleedingLevelsAndExclude() {
        val result = parseDripCsv(
            csv(
                row("2024-03-01", "bleeding.value" to "0", "bleeding.exclude" to "false"),
                row("2024-03-02", "bleeding.value" to "1", "bleeding.exclude" to "false"),
                row("2024-03-03", "bleeding.value" to "2", "bleeding.exclude" to "false"),
                row("2024-03-04", "bleeding.value" to "3", "bleeding.exclude" to "true"),
            ),
        )!!
        assertEquals("drip", result.source)
        assertEquals(
            listOf(BleedingIntensity.SPOTTING, BleedingIntensity.LIGHT, BleedingIntensity.MEDIUM, BleedingIntensity.HEAVY),
            result.days.map { it.bleeding },
        )
        assertEquals(listOf(false, false, false, true), result.days.map { it.bleedingExcluded })
        assertEquals(0, result.skippedEntries)
    }

    @Test
    fun mapsTemperatureExcludeAndNotes() {
        val day = single(
            "temperature.value" to "36.55",
            "temperature.exclude" to "true",
            "temperature.time" to "07:15",
            "temperature.note" to "\"slept badly, woke at 4\"",
            "note.value" to "\"first day back at work.\"",
            "sex.note" to "evening",
            "pain.note" to "left side",
            "mood.note" to "meh",
        )
        assertEquals(36.55, day.temperature!!, 0.0001)
        assertEquals(true, day.temperatureExcluded)
        assertEquals(
            "first day back at work.\n\nTemperature: slept badly, woke at 4\n\nSex: evening\n\nPain: left side\n\nMood: meh",
            day.note,
        )
    }

    @Test
    fun temperatureOutsideHumanRangeIsSkipped() {
        val result = parseDripCsv(csv(row("2024-03-01", "temperature.value" to "98.6", "bleeding.value" to "1")))!!
        assertNull(result.days.single().temperature)
        assertEquals(1, result.skippedEntries)
    }

    @Test
    fun mapsMucusFeelingAndTextureToClosestQuality() {
        fun mucus(feeling: String, texture: String, value: String = "") = single(
            "mucus.feeling" to feeling, "mucus.texture" to texture, "mucus.value" to value, "mucus.exclude" to "false",
        ).mucus
        assertEquals(MucusQuality.DRY, mucus("0", "0", "0"))
        assertEquals(MucusQuality.NOTHING, mucus("1", "0", "1"))
        assertEquals(MucusQuality.MOIST, mucus("2", "0", "2"))
        assertEquals(MucusQuality.EGG_WHITE, mucus("3", "0", "4"))
        assertEquals(MucusQuality.CREAMY, mucus("1", "1", "3"))
        assertEquals(MucusQuality.EGG_WHITE, mucus("0", "2", "4"))
        assertEquals(MucusQuality.NOTHING, mucus("", "0"))
        assertEquals(MucusQuality.CREAMY, mucus("", "", "3"))
    }

    @Test
    fun excludedMucusAndCervixAreSkippedBecauseSoleneHasNoExcludeForThem() {
        val result = parseDripCsv(
            csv(
                row(
                    "2024-03-01",
                    "bleeding.value" to "2",
                    "mucus.feeling" to "2", "mucus.texture" to "1", "mucus.value" to "3", "mucus.exclude" to "true",
                    "cervix.opening" to "1", "cervix.exclude" to "true",
                ),
            ),
        )!!
        val day = result.days.single()
        assertNull(day.mucus)
        assertNull(day.cervix)
        assertEquals(2, result.skippedEntries)
    }

    @Test
    fun mapsCervix() {
        val day = single(
            "cervix.opening" to "2", "cervix.firmness" to "1", "cervix.position" to "0", "cervix.exclude" to "false",
        )
        assertEquals(CervixState(CervixOpening.OPEN, CervixFirmness.SOFT, CervixPosition.LOW), day.cervix)
        assertEquals(
            CervixState(CervixOpening.CLOSED, CervixFirmness.FIRM, CervixPosition.HIGH),
            single("cervix.opening" to "0", "cervix.firmness" to "0", "cervix.position" to "2").cervix,
        )
    }

    @Test
    fun mapsDesire() {
        assertEquals(DesireLevel.LOW, single("desire.value" to "0").desire)
        assertEquals(DesireLevel.MEDIUM, single("desire.value" to "1").desire)
        assertEquals(DesireLevel.HIGH, single("desire.value" to "2").desire)
    }

    @Test
    fun mapsPartnerSexByContraception() {
        assertEquals(SexActivity.PROTECTED, single("sex.partner" to "true", "sex.condom" to "true").sex)
        assertEquals(SexActivity.PROTECTED, single("sex.partner" to "true", "sex.pill" to "true").sex)
        assertEquals(SexActivity.UNPROTECTED, single("sex.partner" to "true", "sex.none" to "true").sex)
        assertEquals(SexActivity.UNPROTECTED, single("sex.partner" to "true").sex)
    }

    @Test
    fun soloSexIsSkipped() {
        val result = parseDripCsv(csv(row("2024-03-01", "sex.solo" to "true", "bleeding.value" to "1")))!!
        assertNull(result.days.single().sex)
        assertEquals(1, result.skippedEntries)
    }

    @Test
    fun mapsPainAndSkipsOvulationPainAndOther() {
        val result = parseDripCsv(
            csv(
                row(
                    "2024-03-01",
                    "pain.cramps" to "true", "pain.headache" to "true", "pain.migraine" to "true",
                    "pain.backache" to "true", "pain.nausea" to "true", "pain.tenderBreasts" to "true",
                    "pain.ovulationPain" to "true", "pain.other" to "true",
                ),
            ),
        )!!
        assertEquals(
            listOf(PainType.CRAMPS, PainType.HEADACHE, PainType.BACKACHE, PainType.NAUSEA, PainType.BREAST_TENDERNESS),
            result.days.single().pain,
        )
        assertEquals(2, result.skippedEntries)
    }

    @Test
    fun mapsMoodAndSkipsFineAndOther() {
        val result = parseDripCsv(
            csv(
                row(
                    "2024-03-01",
                    "mood.happy" to "true", "mood.sad" to "true", "mood.stressed" to "true", "mood.anxious" to "true",
                    "mood.balanced" to "true", "mood.energetic" to "true", "mood.fatigue" to "true",
                    "mood.angry" to "true", "mood.fine" to "true", "mood.other" to "true",
                ),
            ),
        )!!
        assertEquals(
            listOf(Mood.HAPPY, Mood.SAD, Mood.ANXIOUS, Mood.CALM, Mood.ENERGETIC, Mood.TIRED, Mood.IRRITABLE),
            result.days.single().moods,
        )
        assertEquals(2, result.skippedEntries)
    }

    @Test
    fun falseBooleansAreNotLogged() {
        val result = parseDripCsv(
            csv(row("2024-03-01", "bleeding.value" to "1", "pain.cramps" to "false", "mood.other" to "false")),
        )!!
        assertEquals(emptyList<PainType>(), result.days.single().pain)
        assertEquals(0, result.skippedEntries)
    }

    @Test
    fun ignoresUnknownColumnsAndAcceptsOlderSchemasWithFewerColumns() {
        val raw = "date,bleeding.value,bleeding.exclude,somethingNew.value\n2019-05-01,2,false,7\n"
        val result = parseDripCsv(raw)!!
        assertEquals(listOf(CycleDay(LocalDate.of(2019, 5, 1), bleeding = BleedingIntensity.MEDIUM)), result.days)
        assertEquals(0, result.skippedEntries)
    }

    @Test
    fun badRowsAreSkippedAndCounted() {
        val result = parseDripCsv(
            csv(
                row("not-a-date", "bleeding.value" to "1"),
                row("2024-03-02", "bleeding.value" to "9"),
                row("2024-03-03", "bleeding.value" to "heavy", "temperature.value" to "36.4"),
                "2024-03-04,36.6",
                "",
                row("2024-03-05", "bleeding.value" to "3"),
            ),
        )!!
        assertEquals(
            listOf(LocalDate.of(2024, 3, 3), LocalDate.of(2024, 3, 4), LocalDate.of(2024, 3, 5)),
            result.days.map { it.date },
        )
        assertEquals(3, result.skippedEntries)
    }

    @Test
    fun daysWithNothingLoggedAreLeftOut() {
        val result = parseDripCsv(csv(row("2024-03-01", "bleeding.exclude" to "false", "pain.cramps" to "false")))!!
        assertEquals(emptyList<CycleDay>(), result.days)
    }

    @Test
    fun headerOnlyFileHasNoDays() {
        val result = parseDripCsv(DRIP_HEADER + "\n")!!
        assertEquals(emptyList<CycleDay>(), result.days)
        assertEquals(0, result.skippedEntries)
    }

    @Test
    fun readsWindowsLineEndingsAndByteOrderMark() {
        val raw = "﻿date,bleeding.value\r\n2024-03-01,1\r\n2024-03-02,2\r\n"
        assertEquals(2, parseDripCsv(raw)!!.days.size)
    }

    @Test
    fun rejectsFilesThatAreNotDripExports() {
        assertNull(parseDripCsv(""))
        assertNull(parseDripCsv("date,flow\n2024-03-01,heavy\n"))
        assertNull(parseDripCsv("Date,Bleeding,Temperature\n2024-03-01,heavy,36.5\n"))
        assertNull(parseDripCsv("{\"app\":\"Solene\",\"cycle_days\":[]}"))
    }

    @Test
    fun csvParserHandlesQuotesCommasAndNewlines() {
        assertEquals(
            listOf(listOf("a", "b, c", "say \"hi\"", "two\nlines"), listOf("x")),
            parseCsv("a,\"b, c\",\"say \"\"hi\"\"\",\"two\nlines\"\nx"),
        )
    }
}
