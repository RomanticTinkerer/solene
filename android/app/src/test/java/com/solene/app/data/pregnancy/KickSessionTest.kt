package com.solene.app.data.pregnancy

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.solene.app.data.datastore.KickSession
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
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class KickSessionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val t0 = 1_700_000_000_000L

    @Test
    fun createsIncrementsAndCompletesKickSession() {
        var sessions = emptyList<KickSession>()

        sessions = KickSessions.startSession(sessions, id = "s1", nowEpochMs = t0)
        assertEquals(1, sessions.size)
        assertEquals(0, KickSessions.activeSession(sessions)?.count)

        // Starting while already active does not overwrite or duplicate.
        sessions = KickSessions.startSession(sessions, id = "s2", nowEpochMs = t0 + 1_000L)
        assertEquals(1, sessions.size)

        repeat(4) {
            sessions = KickSessions.incrementActiveSession(sessions)
        }
        assertEquals(4, KickSessions.activeSession(sessions)?.count)
        assertEquals(15_000L, KickSessions.sessionDurationMs(sessions.first(), nowEpochMs = t0 + 15_000L))

        sessions = KickSessions.finishActiveSession(sessions, nowEpochMs = t0 + 600_000L)
        assertNull(KickSessions.activeSession(sessions))
        assertEquals(1, KickSessions.completedHistory(sessions).size)
        assertEquals(4, KickSessions.completedHistory(sessions).first().count)
        assertEquals(600_000L, KickSessions.sessionDurationMs(sessions.first(), nowEpochMs = t0 + 999_999L))

        // Increment after finish is a no-op.
        sessions = KickSessions.incrementActiveSession(sessions)
        assertEquals(4, sessions.first().count)
    }

    @Test
    fun sortsCompletedHistoryNewestFirstAndExcludesActive() {
        val older = KickSession(id = "old", startedAtEpochMs = t0, endedAtEpochMs = t0 + 300_000L, count = 7)
        val newer = KickSession(id = "new", startedAtEpochMs = t0 + 86_400_000L, endedAtEpochMs = t0 + 86_900_000L, count = 11)
        val active = KickSession(id = "act", startedAtEpochMs = t0 + 172_800_000L, endedAtEpochMs = null, count = 2)

        val history = KickSessions.completedHistory(listOf(older, active, newer))
        assertEquals(listOf("new", "old"), history.map { it.id })
    }

    @Test
    fun kickCountPersistsAcrossRepositoryReload() = runBlocking {
        val dir = tempFolder.newFolder("kicks_persist")
        val pbFile = File(dir, "solene_prefs.preferences_pb")

        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val ds1 = PreferenceDataStoreFactory.create(scope = scope1, produceFile = { pbFile })
            val repo1 = UserPreferencesRepository(ds1)
            repo1.startKickSession(t0)
            repo1.incrementKickCount()
            repo1.incrementKickCount()
        } finally {
            scope1.coroutineContext.job.cancelAndJoin() // waits until the file is free again
        }

        // Fresh repository instance on the same file simulates process restart.
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val ds2 = PreferenceDataStoreFactory.create(scope = scope2, produceFile = { pbFile })
            val repo2 = UserPreferencesRepository(ds2)
            val active = KickSessions.activeSession(repo2.kickSessions.first())
            assertEquals(2, active?.count)

            repo2.finishKickSession(t0 + 120_000L)
            val afterFinish = repo2.kickSessions.first()
            assertNull(KickSessions.activeSession(afterFinish))
            assertEquals(1, KickSessions.completedHistory(afterFinish).size)
            assertEquals(2, KickSessions.completedHistory(afterFinish).first().count)
        } finally {
            scope2.cancel()
        }
    }
}
