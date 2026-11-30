package com.solene.app.ui.pregnancy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.ZoneId
import javax.inject.Inject

data class KickCounterUiState(
    val activeSession: KickSession? = null,
    val activeDurationMs: Long = 0L,
    val history: List<KickSession> = emptyList(),
    val announcement: String = "",
    val zoneId: ZoneId = ZoneId.systemDefault(),
)

@HiltViewModel
class KickCounterViewModel @Inject constructor(
    private val userPrefs: UserPreferencesRepository,
    private val clock: Clock,
) : ViewModel() {

    private val nowEpochMs = MutableStateFlow(clock.millis())
    private val announcement = MutableStateFlow("")

    private val _uiState = MutableStateFlow(KickCounterUiState(zoneId = clock.zone))
    val uiState: StateFlow<KickCounterUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                userPrefs.kickSessions,
                nowEpochMs,
                announcement,
            ) { sessions, now, note ->
                val active = KickSessions.activeSession(sessions)
                KickCounterUiState(
                    activeSession = active,
                    activeDurationMs = active?.let { KickSessions.sessionDurationMs(it, now) } ?: 0L,
                    history = KickSessions.completedHistory(sessions),
                    announcement = note,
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
            announcement.value = "Kick counting session started"
        }
    }

    fun recordMovement() {
        val nextCount = (_uiState.value.activeSession?.count ?: 0) + 1
        viewModelScope.launch(NonCancellable) {
            userPrefs.incrementKickCount()
            val noun = if (nextCount == 1) "movement" else "movements"
            announcement.value = "$nextCount $noun recorded"
        }
    }

    fun finishSession() {
        val now = clock.millis()
        nowEpochMs.value = now
        val session = _uiState.value.activeSession ?: return
        val duration = ContractionStats.formatDurationWords(KickSessions.sessionDurationMs(session, now))
        viewModelScope.launch(NonCancellable) {
            userPrefs.finishKickSession(now)
            val noun = if (session.count == 1) "movement" else "movements"
            announcement.value = "Session finished: ${session.count} $noun in $duration"
        }
    }
}
