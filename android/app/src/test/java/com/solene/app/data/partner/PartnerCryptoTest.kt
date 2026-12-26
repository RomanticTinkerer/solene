package com.solene.app.data.partner

import com.solene.app.data.pregnancy.PregnancyDates.GestationalAge
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.FertilityStatus
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.PregnancySymptom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.Base64

class PartnerCryptoTest {
    private val tracker = PartnerCrypto.newKeyPair()
    private val partner = PartnerCrypto.newKeyPair()
    private val trackerKey = PartnerCrypto.sharedKey(tracker.private, partner.public)
    private val partnerKey = PartnerCrypto.sharedKey(partner.private, tracker.public)
    private val now = OffsetDateTime.parse("2026-10-09T18:00:00+05:30")

    private fun snapshot(shared: Set<ShareField> = ShareField.entries.toSet()) = PartnerSnapshotBuilder.build(
        now = now,
        cycleDay = 12,
        fertility = FertilityStatus(2, FertilityLevel.FERTILE, com.solene.app.text.text(com.solene.app.R.string.preg_add_last_period), predictedNextPeriod = LocalDate.of(2026, 10, 25)),
        fertileToday = true,
        fertileWindow = LocalDate.of(2026, 10, 18)..LocalDate.of(2026, 10, 23),
        today = CycleDay(LocalDate.of(2026, 10, 9), bleeding = BleedingIntensity.LIGHT, pain = listOf(PainType.CRAMPS), note = "private"),
        pregnancy = null,
        shared = shared,
        onPeriod = true,
    )

    @Test
    fun bothSidesDeriveTheSameKeyAndRoundTrip() {
        assertTrue(trackerKey.encoded.contentEquals(partnerKey.encoded))
        val sealed = PartnerCrypto.seal(snapshot(), trackerKey)
        assertTrue(sealed.startsWith("SLNE2."))
        assertTrue("encoded length ${sealed.length}", sealed.length < 1000)
        assertEquals(Opened.Ok(snapshot()), PartnerCrypto.open(sealed, partnerKey, latest = null))
    }

    @Test
    fun tamperedByteFails() {
        val sealed = PartnerCrypto.seal(snapshot(), trackerKey)
        val bytes = Base64.getUrlDecoder().decode(sealed.removePrefix("SLNE2."))
        bytes[bytes.size / 2] = (bytes[bytes.size / 2].toInt() xor 1).toByte()
        val tampered = "SLNE2." + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        assertEquals(Opened.Error.WRONG_KEY, PartnerCrypto.open(tampered, partnerKey, latest = null))
    }

    @Test
    fun replayAndJunkAreRefused() {
        val sealed = PartnerCrypto.seal(snapshot(), trackerKey)
        assertEquals(Opened.Error.NOT_NEWER, PartnerCrypto.open(sealed, partnerKey, latest = snapshot()))
        assertEquals(Opened.Error.NOT_SOLENE, PartnerCrypto.open("hello", partnerKey, latest = null))
        assertEquals(Opened.Error.NEWER_VERSION, PartnerCrypto.open("SLNE3.abc", partnerKey, latest = null))
        val stranger = PartnerCrypto.sharedKey(PartnerCrypto.newKeyPair().private, tracker.public)
        assertEquals(Opened.Error.WRONG_KEY, PartnerCrypto.open(sealed, stranger, latest = null))
    }

    @Test
    fun futureDatedSnapshotDoesNotBlockUpdatesAndHugeCodesAreRefused() {
        val sealed = PartnerCrypto.seal(snapshot(), trackerKey)
        val wrongClock = snapshot().copy(at = "2030-01-01T00:00+05:30")
        assertTrue(PartnerCrypto.open(sealed, partnerKey, wrongClock, now.toInstant()) is Opened.Ok)
        assertEquals(Opened.Error.NOT_SOLENE, PartnerCrypto.open("SLNE2." + "A".repeat(20_000), partnerKey, latest = null))
    }

    @Test
    fun deviceIdIsStableHex() {
        val id = PartnerCrypto.deviceId(tracker.public.encoded)
        assertTrue(id.matches(Regex("[0-9a-f]{32}")))
        assertEquals(id, PartnerCrypto.deviceId(tracker.public.encoded))
    }

    @Test
    fun unsharedFieldsAreAbsentAndNotesNeverGo() {
        val json = PartnerSnapshot.toJson(snapshot(shared = emptySet()))
        assertEquals("""{"v":1,"at":"2026-10-09T18:00+05:30","day":12}""", json)
        val full = PartnerSnapshot.toJson(snapshot())
        assertFalse(full.contains("private"))
        assertTrue(full.contains("\"symptoms\":[\"Cramps\"]"))
        assertTrue(full.contains("\"bleeding\":true"))
    }

    @Test
    fun nothingToShowStillGoesOutAndCarriesNothingElse() {
        // Pregnancy over (or its week not shared): no cycle day, but bleeding and symptoms are logged.
        val today = CycleDay(
            LocalDate.of(2026, 10, 9),
            bleeding = BleedingIntensity.HEAVY,
            pain = listOf(PainType.CRAMPS),
            pregnancySymptoms = listOf(PregnancySymptom.HEARTBURN),
        )
        val everything = ShareField.entries.toSet()
        val ended = PartnerSnapshotBuilder.build(now, null, null, false, null, today, null, everything)
        assertTrue(ended.nothingToShow)
        assertEquals("""{"v":1,"at":"2026-10-09T18:00+05:30","day":0}""", PartnerSnapshot.toJson(ended))
        val hidden = PartnerSnapshotBuilder.build(now, null, null, false, null, today, GestationalAge(20, 5), everything - ShareField.PREGNANCY)
        assertEquals(ended, hidden)
        // It replaces the week that was shown before.
        val week = PartnerSnapshot(at = "2026-10-08T18:00+05:30", day = 141, week = 20)
        assertEquals(Opened.Ok(ended), PartnerCrypto.open(PartnerCrypto.seal(ended, trackerKey), partnerKey, week))
        assertFalse(snapshot().nothingToShow)
    }

    @Test
    fun twoChangesInOneSecondBothArrive() {
        fun at(millis: Long) = PartnerSnapshotBuilder.build(
            now.plusNanos(millis * 1_000_000), 12, null, false, null, null, null, emptySet(),
        )
        val sealed = PartnerCrypto.seal(at(700), trackerKey)
        assertEquals(Opened.Ok(at(700)), PartnerCrypto.open(sealed, partnerKey, latest = at(100)))
        assertEquals(Opened.Error.NOT_NEWER, PartnerCrypto.open(sealed, partnerKey, latest = at(700)))
    }

    @Test
    fun phaseNeverGivesFertileDaysAway() {
        fun sent(phase: Int, fertileToday: Boolean, shared: Set<ShareField>) = PartnerSnapshotBuilder.build(
            now, 13, FertilityStatus(phase, FertilityLevel.FERTILE, com.solene.app.text.text(com.solene.app.R.string.preg_add_last_period)),
            fertileToday, null, null, null, shared,
        ).phase
        val both = setOf(ShareField.PHASE, ShareField.FERTILE_WINDOW)
        // Fertile window off: the same every day of the cycle.
        for (phase in 0..3) assertNull(sent(phase, phase == 2, setOf(ShareField.PHASE)))
        assertEquals(1, sent(1, false, both))
        assertEquals(3, sent(3, false, both))
        assertEquals(2, sent(2, true, both))
        // The rules can't rule it out, but nothing says today is fertile either.
        assertNull(sent(2, false, both))
        assertNull(sent(2, true, setOf(ShareField.FERTILE_WINDOW)))
    }

    @Test
    fun pregnancyWeekGoesOutWithoutACycleDayOnlyWhenShared() {
        val day = CycleDay(
            LocalDate.of(2026, 10, 9),
            bleeding = BleedingIntensity.LIGHT,
            moods = listOf(Mood.TIRED, Mood.UNMOTIVATED),
            pregnancySymptoms = listOf(PregnancySymptom.HEARTBURN, PregnancySymptom.POOR_SLEEP),
        )
        val pregnant = PartnerSnapshotBuilder.build(
            now,
            null,
            null,
            false,
            null,
            day,
            GestationalAge(20, 5),
            setOf(ShareField.PREGNANCY, ShareField.ON_PERIOD, ShareField.SYMPTOMS),
        )
        assertEquals(20, pregnant.week)
        assertEquals(20 * 7 + 5 + 1, pregnant.day)
        assertNull(pregnant.bleeding)
        assertEquals(listOf("Tired", "Low motivation", "Heartburn", "Poor sleep"), pregnant.symptoms)
        assertTrue(ShareField.ON_PERIOD in PartnerSettings().shared)
        assertFalse(ShareField.PREGNANCY in PartnerSettings().shared)
    }

    @Test
    fun pairingCodeAndSafetyNumber() {
        val code = PartnerCrypto.pairingCode(tracker.public.encoded, "Sam")
        val parsed = PartnerCrypto.parsePairingCode("Add me in Solene: $code".let(PartnerCrypto::findCode)!!)
        assertNotNull(parsed)
        assertEquals("Sam", parsed!!.name)
        assertTrue(parsed.publicKey.contentEquals(tracker.public.encoded))
        assertNull(PartnerCrypto.parsePairingCode("SLNP1.bm9wZQ.U2Ft"))
        val spoof = PartnerCrypto.pairingCode(tracker.public.encoded, "Sam\u202Emoc.evil")
        assertEquals("Sammoc.evil", PartnerCrypto.parsePairingCode(spoof)!!.name)
        val number = PartnerCrypto.safetyNumber(tracker.public.encoded, partner.public.encoded)
        assertEquals(number, PartnerCrypto.safetyNumber(partner.public.encoded, tracker.public.encoded))
        assertTrue(number.matches(Regex("\\d{3} \\d{3}")))
    }

    @Test
    fun unknownRoleFallsBackToTracker() {
        assertEquals(PartnerRole.PARTNER, PartnerRole.fromSetting("PARTNER"))
        assertEquals(PartnerRole.TRACKER, PartnerRole.fromSetting("MALE"))
        assertEquals(PartnerRole.TRACKER, PartnerRole.fromSetting(null))
    }

    @Test
    fun pastedCodesKeepATrailingPeriodAndLongNamesStayWhole() {
        val sealed = PartnerCrypto.seal(snapshot(), trackerKey)
        val found = PartnerCrypto.findCode("Update for you: $sealed. See you tonight.")
        assertEquals(sealed, found)
        assertTrue(PartnerCrypto.open(found!!, partnerKey, latest = null) is Opened.Ok)

        val emptyName = PartnerCrypto.pairingCode(tracker.public.encoded, "   ")
        assertEquals("", PartnerCrypto.parsePairingCode(PartnerCrypto.findCode("Add me: $emptyName.")!!)!!.name)

        val longName = "N".repeat(80)
        assertEquals("N".repeat(40), PartnerCrypto.parsePairingCode(PartnerCrypto.pairingCode(tracker.public.encoded, longName))!!.name)

        val splitEmoji = "A".repeat(39) + "\uD83D\uDE00"
        val clipped = PartnerCrypto.parsePairingCode(PartnerCrypto.pairingCode(tracker.public.encoded, splitEmoji))!!.name
        assertEquals("A".repeat(39), clipped)
        assertFalse(clipped.last().isHighSurrogate())

        val keptEmoji = "B".repeat(38) + "\uD83D\uDE00"
        assertEquals(keptEmoji, PartnerCrypto.parsePairingCode(PartnerCrypto.pairingCode(tracker.public.encoded, keptEmoji))!!.name)
    }

    @Test
    fun truncatedVersionsAndClockSkewDoNotThrow() {
        val sealed = PartnerCrypto.seal(snapshot(), trackerKey)
        assertTrue(PartnerCrypto.open(sealed.dropLast(8), partnerKey, latest = null) is Opened.Error)
        assertEquals(Opened.Error.NOT_SOLENE, PartnerCrypto.open("SLNE1.abc", partnerKey, latest = null))
        assertEquals(Opened.Error.NEWER_VERSION, PartnerCrypto.open(PartnerCrypto.seal(snapshot().copy(v = 9), trackerKey), partnerKey, latest = null))
        assertEquals(Opened.Error.NOT_SOLENE, PartnerCrypto.open(PartnerCrypto.seal(snapshot().copy(v = 0), trackerKey), partnerKey, latest = null))

        val ahead = snapshot().copy(at = now.plusHours(1).toString())
        assertTrue(PartnerCrypto.open(PartnerCrypto.seal(ahead, trackerKey), partnerKey, latest = null, now = now.toInstant()) is Opened.Ok)
        assertEquals(Opened.Error.NOT_NEWER, PartnerCrypto.open(sealed, partnerKey, latest = ahead, now = now.toInstant()))
        val farAhead = snapshot().copy(at = now.plusDays(2).toString())
        assertTrue(PartnerCrypto.open(sealed, partnerKey, latest = farAhead, now = now.toInstant()) is Opened.Ok)

        val missing = PartnerSnapshot.fromJson("""{"v":1,"at":"2026-10-09T18:00+05:30","day":4}""")
        assertEquals(4, missing?.day)
        assertNull(missing?.phase)
        assertNull(missing?.symptoms)
        assertNull(missing?.week)
        assertNull(PartnerSnapshot.fromJson("""{"v":1,"at":"2026-10-09T18:00+05:30"}"""))
        assertNull(PartnerSnapshot.fromJson("""{"v":1,"at":"not-a-date","day":4}"""))
    }

    @Test
    fun unsharedFieldsStayOutOfCyclePregnancyAndDefaultShares() {
        val day = CycleDay(
            date = LocalDate.of(2026, 10, 9),
            bleeding = BleedingIntensity.MEDIUM,
            temperature = 36.55,
            mucus = MucusQuality.EGG_WHITE,
            note = "secret note",
            pregnancySymptoms = listOf(PregnancySymptom.HEARTBURN),
        )
        val fertility = FertilityStatus(
            2,
            FertilityLevel.FERTILE,
            com.solene.app.text.text(com.solene.app.R.string.preg_add_last_period),
            predictedNextPeriod = LocalDate.of(2026, 10, 25),
        )
        val window = LocalDate.of(2026, 10, 18)..LocalDate.of(2026, 10, 23)
        val defaults = ShareField.entries.filter { it.default }.toSet()

        val cycleJson = PartnerSnapshot.toJson(
            PartnerSnapshotBuilder.build(now, 12, fertility, true, window, day, pregnancy = null, shared = defaults, onPeriod = true),
        )
        assertFalse(cycleJson.contains("phase"))
        assertTrue(cycleJson.contains("\"bleeding\":true"))
        assertFalse(cycleJson.contains("secret"))
        assertFalse(cycleJson.contains("36.55"))
        assertFalse(cycleJson.contains("Heartburn"))
        assertFalse(cycleJson.contains("fertile"))
        assertFalse(cycleJson.contains("week"))
        assertFalse(cycleJson.contains("symptoms"))


        val pregnantJson = PartnerSnapshot.toJson(
            PartnerSnapshotBuilder.build(now, null, fertility, true, window, day, pregnancy = GestationalAge(20, 5), shared = setOf(ShareField.PREGNANCY)),
        )
        assertTrue(pregnantJson.contains("\"week\":20"))
        assertFalse(pregnantJson.contains("bleeding"))
        assertFalse(pregnantJson.contains("Heartburn"))
        assertFalse(pregnantJson.contains("phase"))
        assertFalse(pregnantJson.contains("secret"))
        assertFalse(pregnantJson.contains("36.55"))

        val quiet = PartnerSnapshotBuilder.build(
            now, 3, null, false, null,
            day.copy(pregnancySymptoms = emptyList(), bleeding = null),
            pregnancy = null,
            shared = setOf(ShareField.SYMPTOMS),
        )
        assertFalse(PartnerSnapshot.toJson(quiet).contains("symptoms"))
    }
}
