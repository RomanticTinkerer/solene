package com.solene.app.ui.pregnancy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.R
import com.solene.app.data.datastore.KickSession
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.pregnancy.ContractionStats
import com.solene.app.data.pregnancy.KickSessions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.ZoneId
import javax.inject.Inject

data class KickCounterUiState(
    val activeSession: KickSession? = null,
    val activeDurationMs: Long = 0L,
    val history: List<KickSession> = emptyList(),
    val announcement: Spoken = Spoken(),
    val zoneId: ZoneId = ZoneId.systemDefault(),
)

@HiltViewModel
class KickCounterViewModel @Inject constructor(
    private val userPrefs: UserPreferencesRepository,
    private val clock: Clock,
) : ViewModel() {

    private val nowEpochMs = MutableStateFlow(clock.millis())

    private val _uiState = MutableStateFlow(KickCounterUiState(zoneId = clock.zone))
    val uiState: StateFlow<KickCounterUiState> = _uiState.asStateFlow()

    init {
        val sessionEvents = userPrefs.shownKickSessions
            .distinctUntilChanged()
            .scan(KickSessionSnapshot()) { previous, current ->
                KickSessionSnapshot(
                    sessions = current,
                    announcement = nextKickAnnouncement(previous.sessions, current, previous.announcement),
                )
            }
            .filter { it.sessions != null }

        viewModelScope.launch {
            combine(
                sessionEvents,
                nowEpochMs,
            ) { snapshot, now ->
                val sessions = snapshot.sessions.orEmpty()
                val active = KickSessions.activeSession(sessions)
                KickCounterUiState(
                    activeSession = active,
                    activeDurationMs = active?.let { KickSessions.sessionDurationMs(it, now) } ?: 0L,
                    history = KickSessions.completedHistory(sessions),
                    announcement = snapshot.announcement,
                    zoneId = clock.zone,
                )
            }.collect { _uiState.value = it }
        }

        viewModelScope.launch {
            while (isActive) {
                nowEpochMs.value = clock.millis()
                delay(500L)
            }
        }
    }

    fun startSession() {
        val now = clock.millis()
        nowEpochMs.value = now
        viewModelScope.launch(NonCancellable) {
            userPrefs.startKickSession(now)
        }
    }

    fun recordMovement() {
        viewModelScope.launch(NonCancellable) {
            userPrefs.incrementKickCount()
        }
    }

    fun finishSession() {
        val now = clock.millis()
        nowEpochMs.value = now
        viewModelScope.launch(NonCancellable) {
            userPrefs.finishKickSession(now)
        }
    }
}

private data class KickSessionSnapshot(
    val sessions: List<KickSession>? = null,
    val announcement: Spoken = Spoken(),
)

internal fun nextKickAnnouncement(
    previous: List<KickSession>?,
    current: List<KickSession>,
    lastAnnouncement: Spoken,
): Spoken {
    if (previous == null) return Spoken()
    val prevActive = KickSessions.activeSession(previous)
    val nextActive = KickSessions.activeSession(current)
    return when {
        prevActive == null && nextActive != null -> Spoken(res = R.string.pregnancy_kick_started)
        prevActive != null && nextActive != null &&
            nextActive.id == prevActive.id && nextActive.count > prevActive.count ->
            Spoken(
                plural = R.plurals.pregnancy_kick_recorded,
                quantity = nextActive.count,
                args = listOf(nextActive.count),
            )
        prevActive != null && nextActive == null -> {
            val finished = current.firstOrNull { it.id == prevActive.id && it.endedAtEpochMs != null }
                ?: return lastAnnouncement
            val duration = ContractionStats.formatDurationSpoken(
                KickSessions.sessionDurationMs(finished, finished.endedAtEpochMs ?: finished.startedAtEpochMs),
            )
            Spoken(
                plural = R.plurals.pregnancy_kick_finished,
                quantity = finished.count,
                args = listOf(finished.count, duration),
            )
        }
        else -> lastAnnouncement
    }
}
