package com.solene.app.ui.settings.dev

import com.solene.app.data.partner.Opened
import com.solene.app.data.partner.PartnerCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

class PartnerPreviewTest {
    private val now = OffsetDateTime.parse("2026-10-09T18:00:00+05:30")

    @Test
    fun allPresetsProduceValidSnapshots() {
        PARTNER_PREVIEW_PRESETS.forEach { preset ->
            assertTrue(preset.label, preset.draft.isValid)
            assertNotNull(preset.label, preset.draft.toSnapshot(now))
        }
        val stale = PARTNER_PREVIEW_PRESETS.last().draft.toSnapshot(now)!!
        assertEquals("2026-09-29T18:00+05:30", stale.at)
        assertEquals("2026-10-22", stale.period)
    }

    @Test
    fun invalidDraftReturnsNullSnapshot() {
        assertNull(FakeSnapshotDraft(cycleDay = "0").toSnapshot(now))
        assertNull(FakeSnapshotDraft(daysAgo = "-1").toSnapshot(now))
        assertNull(FakeSnapshotDraft(pregnancyWeek = "99").toSnapshot(now))
        assertNull(FakeSnapshotDraft(daysUntilPeriod = "abc").toSnapshot(now))
    }

    @Test
    fun tamperSealedCodeIsRefusedByOpen() {
        val tracker = PartnerCrypto.newKeyPair()
        val partner = PartnerCrypto.newKeyPair()
        val trackerKey = PartnerCrypto.sharedKey(tracker.private, partner.public)
        val partnerKey = PartnerCrypto.sharedKey(partner.private, tracker.public)
        val snapshot = PARTNER_PREVIEW_PRESETS.first().draft.toSnapshot(now)!!
        val sealed = PartnerCrypto.seal(snapshot, trackerKey)

        assertEquals(Opened.Ok(snapshot), PartnerCrypto.open(sealed, partnerKey, latest = null, now = now.toInstant()))
        assertEquals(
            Opened.Error.WRONG_KEY,
            PartnerCrypto.open(tamperSealedCode(sealed), partnerKey, latest = null, now = now.toInstant()),
        )
    }
}
