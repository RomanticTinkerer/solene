package com.solene.app.data.partner

import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.FertilityLevel
import com.solene.app.domain.model.FertilityStatus
import com.solene.app.domain.model.Mood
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
        fertility = FertilityStatus(2, FertilityLevel.FERTILE, "", predictedNextPeriod = LocalDate.of(2026, 10, 25)),
        fertileWindow = LocalDate.of(2026, 10, 18)..LocalDate.of(2026, 10, 23),
        today = CycleDay(LocalDate.of(2026, 10, 9), bleeding = BleedingIntensity.LIGHT, pain = listOf(PainType.CRAMPS), note = "private"),
        pregnancyWeek = null,
        shared = shared,
    )!!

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
        assertNull(PartnerSnapshotBuilder.build(now, null, null, null, null, null, emptySet()))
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
            null,
            day,
            20,
            setOf(ShareField.PREGNANCY, ShareField.ON_PERIOD, ShareField.SYMPTOMS),
        )
        assertEquals(20, pregnant?.week)
        assertNull(pregnant?.bleeding)
        assertEquals(listOf("Tired", "Low motivation", "Heartburn", "Poor sleep"), pregnant?.symptoms)
        assertNull(PartnerSnapshotBuilder.build(now, null, null, null, null, 20, emptySet()))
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
}
