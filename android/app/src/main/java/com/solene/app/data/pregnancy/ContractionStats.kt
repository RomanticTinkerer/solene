package com.solene.app.data.pregnancy

import com.solene.app.data.datastore.ContractionAlertRule
import com.solene.app.data.datastore.ContractionEntry
import com.solene.app.data.datastore.ContractionSession
import kotlin.math.roundToLong

/**
 * Pure timing, summary, and custom alert-matching functions for contractions.
 */
object ContractionStats {

    const val ONE_HOUR_MS = 3_600_000L

    /** Anything shorter is a mis-tap. */
    const val MIN_CONTRACTION_MS = 5_000L

    /** This long after the last contraction, the next one starts a new session. */
    private const val SESSION_GAP_MS = 2 * ONE_HOUR_MS

    data class ContractionSummary(
        val entry: ContractionEntry,
        val durationMs: Long?,
        val intervalFromPreviousMs: Long?,
    )

    data class OneHourSummary(
        val count: Int,
        val averageDurationMs: Long?,
        val averageIntervalMs: Long?,
    )

    fun durationMs(entry: ContractionEntry, nowEpochMs: Long? = null): Long? {
        val end = entry.endEpochMs ?: nowEpochMs ?: return null
        return (end - entry.startEpochMs).coerceAtLeast(0L)
    }

    /**
     * Returns entries sorted chronologically with each contraction's completed duration
     * and start-to-start interval from the preceding contraction.
     */
    fun summarizeEntries(entries: List<ContractionEntry>): List<ContractionSummary> {
        val sorted = entries.sortedBy { it.startEpochMs }
        return sorted.mapIndexed { index, entry ->
            val interval = if (index == 0) {
                null
            } else {
                (entry.startEpochMs - sorted[index - 1].startEpochMs).coerceAtLeast(0L)
            }
            ContractionSummary(
                entry = entry,
                durationMs = durationMs(entry),
                intervalFromPreviousMs = interval,
            )
        }
    }

    /**
     * Summarizes contractions whose start falls within the last 60 minutes up to [nowEpochMs].
     */
    fun oneHourSummary(entries: List<ContractionEntry>, nowEpochMs: Long): OneHourSummary {
        val windowStart = nowEpochMs - ONE_HOUR_MS
        val inWindow = entries
            .filter { it.startEpochMs in windowStart..nowEpochMs }
            .sortedBy { it.startEpochMs }
        val completedDurations = inWindow.mapNotNull { durationMs(it) }
        val intervals = inWindow.zipWithNext { prev, next ->
            (next.startEpochMs - prev.startEpochMs).coerceAtLeast(0L)
        }
        return OneHourSummary(
            count = inWindow.size,
            averageDurationMs = completedDurations.averageRoundedOrNull(),
            averageIntervalMs = intervals.averageRoundedOrNull(),
        )
    }

    /**
     * Checks whether the latest contiguous run of completed contractions matches the user's
     * custom `X / Y / Z` rule ("<= X min apart, lasting >= Y sec, for Z min").
     *
     * Ships no built-in clinical threshold: returns false when [rule] is null or non-positive.
     */
    fun matchesAlertRule(
        entries: List<ContractionEntry>,
        rule: ContractionAlertRule?,
        nowEpochMs: Long,
    ): Boolean {
        if (rule == null) return false
        if (rule.maxIntervalMinutes <= 0 || rule.minDurationSeconds <= 0 || rule.sustainedMinutes <= 0) {
            return false
        }

        val maxIntervalMs = rule.maxIntervalMinutes * 60_000L
        val minDurationMs = rule.minDurationSeconds * 1_000L
        val sustainedMs = rule.sustainedMinutes * 60_000L

        val upToNow = entries.filter { it.startEpochMs <= nowEpochMs }.sortedBy { it.startEpochMs }
        val completed = upToNow.filter { it.endEpochMs != null }
        if (completed.size < 2) return false

        val lastCompleted = completed.last()
        val lastEnd = lastCompleted.endEpochMs ?: return false
        val activeAfter = upToNow.lastOrNull {
            it.endEpochMs == null && it.startEpochMs >= lastCompleted.startEpochMs
        }
        val trailingGapMs = if (activeAfter != null) {
            activeAfter.startEpochMs - lastCompleted.startEpochMs
        } else {
            nowEpochMs - lastCompleted.startEpochMs
        }
        if (trailingGapMs > maxIntervalMs) return false

        if ((lastEnd - lastCompleted.startEpochMs).coerceAtLeast(0L) < minDurationMs) {
            return false
        }

        var earliestStart = lastCompleted.startEpochMs
        var streakCount = 1
        for (i in completed.lastIndex - 1 downTo 0) {
            val cur = completed[i]
            val next = completed[i + 1]
            val curDuration = (cur.endEpochMs!! - cur.startEpochMs).coerceAtLeast(0L)
            val interval = (next.startEpochMs - cur.startEpochMs).coerceAtLeast(0L)
            if (curDuration < minDurationMs || interval > maxIntervalMs) break
            earliestStart = cur.startEpochMs
            streakCount++
        }

        return streakCount >= 2 && (lastEnd - earliestStart) >= sustainedMs
    }

    fun currentSession(sessions: List<ContractionSession>): ContractionSession? =
        sessions.maxByOrNull { it.startedAtEpochMs }

    fun pastSessions(sessions: List<ContractionSession>): List<ContractionSession> {
        val current = currentSession(sessions) ?: return emptyList()
        return sessions
            .filter { it.id != current.id && it.entries.isNotEmpty() }
            .sortedByDescending { it.startedAtEpochMs }
    }

    fun activeEntry(sessions: List<ContractionSession>): ContractionEntry? =
        currentSession(sessions)?.entries?.lastOrNull { it.endEpochMs == null }

    fun startContraction(
        sessions: List<ContractionSession>,
        newSessionId: String,
        nowEpochMs: Long,
    ): List<ContractionSession> {
        if (activeEntry(sessions) != null) return sessions
        val entry = ContractionEntry(startEpochMs = nowEpochMs, endEpochMs = null)
        val current = currentSession(sessions)
        val lastEnd = current?.entries?.mapNotNull { it.endEpochMs }?.maxOrNull()
        if (current == null || (lastEnd != null && nowEpochMs - lastEnd > SESSION_GAP_MS)) {
            return sessions + ContractionSession(
                id = newSessionId,
                startedAtEpochMs = nowEpochMs,
                entries = listOf(entry),
            )
        }
        return sessions.map { session ->
            if (session.id == current.id) {
                // An empty session starts now, however long ago it was opened.
                session.copy(
                    startedAtEpochMs = if (session.entries.isEmpty()) nowEpochMs else session.startedAtEpochMs,
                    entries = session.entries + entry,
                )
            } else {
                session
            }
        }
    }

    /** Ends the running contraction, or drops it when it was shorter than [MIN_CONTRACTION_MS]. */
    fun stopActiveContraction(
        sessions: List<ContractionSession>,
        nowEpochMs: Long,
    ): List<ContractionSession> {
        val current = currentSession(sessions) ?: return sessions
        val activeIndex = current.entries.indexOfLast { it.endEpochMs == null }
        if (activeIndex < 0) return sessions
        return sessions.map { session ->
            if (session.id != current.id) {
                session
            } else {
                val updatedEntries = session.entries.mapIndexedNotNull { idx, entry ->
                    when {
                        idx != activeIndex -> entry
                        nowEpochMs - entry.startEpochMs < MIN_CONTRACTION_MS -> null
                        else -> entry.copy(endEpochMs = nowEpochMs)
                    }
                }
                session.copy(entries = updatedEntries)
            }
        }
    }

    /** Takes the contractions in [part] out of the session they belong to. */
    fun delete(sessions: List<ContractionSession>, part: ContractionSession): List<ContractionSession> =
        sessions.map { if (it.id == part.id) it.copy(entries = it.entries - part.entries.toSet()) else it }

    /** Puts back what [delete] took out, next to anything timed since. */
    fun restore(sessions: List<ContractionSession>, part: ContractionSession): List<ContractionSession> =
        sessions.map {
            if (it.id != part.id) {
                it
            } else {
                it.copy(
                    startedAtEpochMs = minOf(it.startedAtEpochMs, part.startedAtEpochMs),
                    entries = (it.entries + part.entries).distinct().sortedBy { entry -> entry.startEpochMs },
                )
            }
        }

    fun startNewSession(
        sessions: List<ContractionSession>,
        newSessionId: String,
        nowEpochMs: Long,
    ): List<ContractionSession> {
        val current = currentSession(sessions)
        if (current != null && current.entries.isEmpty()) return sessions
        if (activeEntry(sessions) != null) return sessions
        return sessions + ContractionSession(
            id = newSessionId,
            startedAtEpochMs = nowEpochMs,
            entries = emptyList(),
        )
    }

    fun formatTimerClock(ms: Long): com.solene.app.text.ResText {
        val (hours, minutes, seconds) = split(ms)
        return if (hours > 0L) {
            com.solene.app.text.text(com.solene.app.R.string.contraction_clock_hms, hours, minutes, seconds)
        } else {
            com.solene.app.text.text(com.solene.app.R.string.contraction_clock_ms, minutes, seconds)
        }
    }

    /** Like [formatDurationWords] but for screen readers, which can read "1m" as "1 metre". */
    fun formatDurationSpoken(ms: Long): com.solene.app.text.ResText {
        val (hours, minutes, seconds) = split(ms)
        return when {
            hours > 0L -> com.solene.app.text.text(com.solene.app.R.string.contraction_spoken_hr, hours, minutes)
            minutes > 0L && seconds > 0L ->
                com.solene.app.text.text(com.solene.app.R.string.contraction_spoken_min_sec, minutes, seconds)
            minutes > 0L -> com.solene.app.text.text(com.solene.app.R.string.contraction_spoken_min, minutes)
            else -> com.solene.app.text.text(com.solene.app.R.string.contraction_spoken_sec, seconds)
        }
    }

    fun formatDurationWords(ms: Long): com.solene.app.text.ResText {
        val (hours, minutes, seconds) = split(ms)
        return when {
            hours > 0L -> com.solene.app.text.text(com.solene.app.R.string.contraction_words_hr, hours, minutes)
            minutes > 0L && seconds > 0L ->
                com.solene.app.text.text(com.solene.app.R.string.contraction_words_min_sec, minutes, seconds)
            minutes > 0L -> com.solene.app.text.text(com.solene.app.R.string.contraction_words_min, minutes)
            else -> com.solene.app.text.text(com.solene.app.R.string.contraction_words_sec, seconds)
        }
    }

    /** English abbreviations for the doctor report, which stays in English. */
    fun formatDurationWordsEnglish(ms: Long): String {
        val (hours, minutes, seconds) = split(ms)
        return when {
            hours > 0L -> "${hours}h ${minutes}m"
            minutes > 0L && seconds > 0L -> "${minutes}m ${seconds}s"
            minutes > 0L -> "${minutes}m"
            else -> "${seconds}s"
        }
    }

    private fun split(ms: Long): Triple<Long, Long, Long> {
        val totalSeconds = (ms / 1_000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return Triple(hours, minutes, seconds)
    }
}

private fun List<Long>.averageRoundedOrNull(): Long? {
    if (isEmpty()) return null
    return average().roundToLong()
}
