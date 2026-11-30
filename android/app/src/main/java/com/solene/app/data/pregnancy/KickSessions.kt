package com.solene.app.data.pregnancy

import com.solene.app.data.datastore.KickSession

/**
 * Pure session-management and history helpers for kick counting.
 *
 * No pass/fail score or fixed threshold is computed: guidance on fixed counts
 * differs by country (NHS vs ACOG guidance to verify).
 */
object KickSessions {

    fun activeSession(sessions: List<KickSession>): KickSession? =
        sessions.lastOrNull { it.endedAtEpochMs == null }

    fun startSession(
        sessions: List<KickSession>,
        id: String,
        nowEpochMs: Long,
    ): List<KickSession> {
        if (activeSession(sessions) != null) return sessions
        return sessions + KickSession(
            id = id,
            startedAtEpochMs = nowEpochMs,
            endedAtEpochMs = null,
            count = 0,
        )
    }

    fun incrementActiveSession(sessions: List<KickSession>): List<KickSession> {
        val active = activeSession(sessions) ?: return sessions
        return sessions.map { session ->
            if (session.id == active.id) session.copy(count = session.count + 1) else session
        }
    }

    fun finishActiveSession(
        sessions: List<KickSession>,
        nowEpochMs: Long,
    ): List<KickSession> {
        val active = activeSession(sessions) ?: return sessions
        val endedAt = maxOf(active.startedAtEpochMs, nowEpochMs)
        return sessions.map { session ->
            if (session.id == active.id) session.copy(endedAtEpochMs = endedAt) else session
        }
    }

    fun completedHistory(sessions: List<KickSession>): List<KickSession> =
        sessions
            .filter { it.endedAtEpochMs != null }
            .sortedByDescending { it.startedAtEpochMs }

    fun sessionDurationMs(session: KickSession, nowEpochMs: Long): Long {
        val end = session.endedAtEpochMs ?: nowEpochMs
        return (end - session.startedAtEpochMs).coerceAtLeast(0L)
    }
}
