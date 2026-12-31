package com.solene.app.data.pregnancy

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.solene.app.data.datastore.ContractionAlertRule
import com.solene.app.data.datastore.ContractionEntry
import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.datastore.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ContractionStatsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val t0 = 1_700_000_000_000L
    private fun min(m: Long) = m * 60_000L
    private fun sec(s: Long) = s * 1_000L

    @Test
    fun calculatesDurationsAndStartToStartIntervals() {
        val entries = listOf(
            // Deliberately unsorted to verify chronological sorting.
            ContractionEntry(startEpochMs = t0 + min(12), endEpochMs = t0 + min(12) + sec(55)),
            ContractionEntry(startEpochMs = t0, endEpochMs = t0 + sec(45)),
            ContractionEntry(startEpochMs = t0 + min(5), endEpochMs = t0 + min(5) + sec(60)),
            ContractionEntry(startEpochMs = t0 + min(18), endEpochMs = null),
        )

        val summaries = ContractionStats.summarizeEntries(entries)
        assertEquals(4, summaries.size)

        assertEquals(sec(45), summaries[0].durationMs)
        assertNull(summaries[0].intervalFromPreviousMs)

        assertEquals(sec(60), summaries[1].durationMs)
        assertEquals(min(5), summaries[1].intervalFromPreviousMs)

        assertEquals(sec(55), summaries[2].durationMs)
        assertEquals(min(7), summaries[2].intervalFromPreviousMs)

        assertNull(summaries[3].durationMs)
        assertEquals(min(6), summaries[3].intervalFromPreviousMs)
        assertEquals(sec(30), ContractionStats.durationMs(entries[3], nowEpochMs = t0 + min(18) + sec(30)))
    }

    @Test
    fun calculatesOneHourSummaryFromEntriesInLast60Minutes() {
        val now = t0 + min(90)
        val entries = listOf(
            // Outside 1-hour window (starts at +10m, window starts at +30m).
            ContractionEntry(startEpochMs = t0 + min(10), endEpochMs = t0 + min(10) + sec(120)),
            // Inside 1-hour window.
            ContractionEntry(startEpochMs = t0 + min(40), endEpochMs = t0 + min(40) + sec(50)),
            ContractionEntry(startEpochMs = t0 + min(45), endEpochMs = t0 + min(45) + sec(70)),
            ContractionEntry(startEpochMs = t0 + min(53), endEpochMs = t0 + min(53) + sec(60)),
            // Active entry inside window does not break average duration of completed entries.
            ContractionEntry(startEpochMs = t0 + min(88), endEpochMs = null),
        )

        val summary = ContractionStats.oneHourSummary(entries, nowEpochMs = now)
        assertEquals(4, summary.count)
        // Completed durations in window: 50s, 70s, 60s -> avg 60s.
        assertEquals(sec(60), summary.averageDurationMs)
        // Intervals in window: 5m, 8m, 35m -> avg (5+8+35)/3 = 16m.
        assertEquals(min(16), summary.averageIntervalMs)
    }

    @Test
    fun oneHourSummaryReturnsNullIntervalWhenFewerThanTwoInWindow() {
        val now = t0 + min(120)
        val entries = listOf(
            ContractionEntry(startEpochMs = t0, endEpochMs = t0 + sec(45)),
            ContractionEntry(startEpochMs = t0 + min(100), endEpochMs = t0 + min(100) + sec(50)),
        )

        val summary = ContractionStats.oneHourSummary(entries, nowEpochMs = now)
        assertEquals(1, summary.count)
        assertEquals(sec(50), summary.averageDurationMs)
        assertNull(summary.averageIntervalMs)
    }

    @Test
    fun customAlertRuleMatchesOnlyWhenXYZConditionsHold() {
        // Alert when <= 5 min apart, lasting >= 60 sec, for 20 min.
        val rule = ContractionAlertRule(
            maxIntervalMinutes = 5,
            minDurationSeconds = 60,
            sustainedMinutes = 20,
        )

        val matchingRun = (0L..20L step 4L).map { m ->
            ContractionEntry(startEpochMs = t0 + min(m), endEpochMs = t0 + min(m) + sec(65))
        }
        assertTrue(ContractionStats.matchesAlertRule(matchingRun, rule, nowEpochMs = t0 + min(22)))

        // Null or invalid rule never matches.
        assertFalse(ContractionStats.matchesAlertRule(matchingRun, null, nowEpochMs = t0 + min(22)))
        assertFalse(
            ContractionStats.matchesAlertRule(
                matchingRun,
                ContractionAlertRule(0, 60, 20),
                nowEpochMs = t0 + min(22),
            ),
        )

        // Short contraction in the middle breaks the sustained run (< 20 min after it).
        val brokenByDuration = matchingRun.toMutableList().apply {
            this[2] = ContractionEntry(startEpochMs = t0 + min(8), endEpochMs = t0 + min(8) + sec(30))
        }
        assertFalse(ContractionStats.matchesAlertRule(brokenByDuration, rule, nowEpochMs = t0 + min(22)))

        // Gap > 5 min breaks the sustained run.
        val brokenByGap = listOf(
            ContractionEntry(startEpochMs = t0, endEpochMs = t0 + sec(65)),
            ContractionEntry(startEpochMs = t0 + min(4), endEpochMs = t0 + min(4) + sec(65)),
            ContractionEntry(startEpochMs = t0 + min(12), endEpochMs = t0 + min(12) + sec(65)),
            ContractionEntry(startEpochMs = t0 + min(16), endEpochMs = t0 + min(16) + sec(65)),
            ContractionEntry(startEpochMs = t0 + min(20), endEpochMs = t0 + min(20) + sec(65)),
        )
        assertFalse(ContractionStats.matchesAlertRule(brokenByGap, rule, nowEpochMs = t0 + min(22)))

        // Stops matching once more than X min pass with no new contraction.
        assertFalse(ContractionStats.matchesAlertRule(matchingRun, rule, nowEpochMs = t0 + min(26)))

        // Continues matching if a new contraction is actively running within X min of the last one.
        val withActive = matchingRun + ContractionEntry(startEpochMs = t0 + min(24), endEpochMs = null)
        assertTrue(ContractionStats.matchesAlertRule(withActive, rule, nowEpochMs = t0 + min(24) + sec(30)))
    }

    @Test
    fun aNewSessionStartsMoreThanTwoHoursAfterTheLastContraction() {
        val old = ContractionSession("old", t0, listOf(ContractionEntry(t0, t0 + min(1))))
        val sameSession = ContractionStats.startContraction(listOf(old), "new", t0 + min(121))
        assertEquals(listOf("old"), sameSession.map { it.id })
        assertEquals(2, sameSession.single().entries.size)

        val split = ContractionStats.startContraction(listOf(old), "new", t0 + min(121) + 1)
        assertEquals(listOf("old", "new"), split.map { it.id })
        assertEquals(old, split.first())

        // An empty session opened long ago is dated by its first contraction.
        val empty = ContractionSession("empty", t0)
        assertEquals(t0 + min(500), ContractionStats.startContraction(listOf(empty), "new", t0 + min(500)).single().startedAtEpochMs)
    }

    @Test
    fun aMisTapIsNotKept() {
        val first = ContractionEntry(t0 - min(5), t0 - min(4))
        val running = listOf(ContractionSession("s", t0 - min(5), listOf(first, ContractionEntry(t0))))
        assertEquals(listOf(first), ContractionStats.stopActiveContraction(running, t0 + sec(5) - 1).single().entries)
        assertEquals(
            listOf(first, ContractionEntry(t0, t0 + sec(5))),
            ContractionStats.stopActiveContraction(running, t0 + sec(5)).single().entries,
        )
    }

    @Test
    fun undoPutsADeletedContractionBackNextToNewerOnes() {
        val entries = (0L..2L).map { ContractionEntry(t0 + min(it * 5), t0 + min(it * 5 + 1)) }
        val session = ContractionSession("s", t0, entries)
        val other = ContractionSession("other", t0 - min(600), listOf(ContractionEntry(t0 - min(600), t0 - min(599))))
        val part = session.copy(entries = listOf(entries[1]))

        val deleted = ContractionStats.delete(listOf(other, session), part)
        assertEquals(listOf(other, session.copy(entries = listOf(entries[0], entries[2]))), deleted)

        val newer = ContractionStats.startContraction(deleted, "new", t0 + min(15))
        assertEquals(entries + ContractionEntry(t0 + min(15)), ContractionStats.restore(newer, part).last().entries)

        // The whole session, with a new contraction before the undo.
        val cleared = ContractionStats.startContraction(ContractionStats.delete(listOf(session), session), "new", t0 + min(20))
        assertEquals(
            session.copy(entries = entries + ContractionEntry(t0 + min(20))),
            ContractionStats.restore(cleared, session).single(),
        )
    }

    @Test
    fun startAndStopContractionPersistAcrossRepositoryReload() = runBlocking {
        val dir = tempFolder.newFolder("contractions_persist")
        val pbFile = File(dir, "solene_prefs.preferences_pb")
        val rule = ContractionAlertRule(maxIntervalMinutes = 5, minDurationSeconds = 60, sustainedMinutes = 60)

        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val ds1 = PreferenceDataStoreFactory.create(scope = scope1, produceFile = { pbFile })
            val repo1 = UserPreferencesRepository(ds1)
            repo1.startContraction(t0)
            repo1.updateContractionAlertRule(rule)
        } finally {
            scope1.coroutineContext.job.cancelAndJoin() // waits until the file is free again
        }

        // Fresh repository instance on the same file simulates process restart.
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val ds2 = PreferenceDataStoreFactory.create(scope = scope2, produceFile = { pbFile })
            val repo2 = UserPreferencesRepository(ds2)
            val sessionsAfterStart = repo2.contractionSessions.first()
            assertEquals(1, sessionsAfterStart.size)
            assertEquals(t0, ContractionStats.activeEntry(sessionsAfterStart)?.startEpochMs)
            assertEquals(rule, repo2.contractionAlertRule.first())

            repo2.stopActiveContraction(t0 + sec(50))
            val sessionsAfterStop = repo2.contractionSessions.first()
            assertNull(ContractionStats.activeEntry(sessionsAfterStop))
            assertEquals(sec(50), ContractionStats.durationMs(sessionsAfterStop.first().entries.first()))
        } finally {
            scope2.cancel()
        }
    }
}
