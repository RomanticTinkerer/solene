package com.solene.app.ui.pregnancy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.R
import com.solene.app.data.datastore.ContractionAlertRule
import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.pregnancy.ContractionStats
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

data class ContractionTimerUiState(
    val isContractionActive: Boolean = false,
    val activeElapsedMs: Long = 0L,
    val currentSessionEntries: List<ContractionStats.ContractionSummary> = emptyList(),
    val pastSessions: List<ContractionSession> = emptyList(),
    val oneHourSummary: ContractionStats.OneHourSummary = ContractionStats.OneHourSummary(0, null, null),
    val alertRule: ContractionAlertRule? = null,
    val alertRuleMatched: Boolean = false,
    val canStartNewSession: Boolean = false,
    val announcement: Spoken = Spoken(),
    val zoneId: ZoneId = ZoneId.systemDefault(),
)

@HiltViewModel
class ContractionTimerViewModel @Inject constructor(
    private val userPrefs: UserPreferencesRepository,
    private val clock: Clock,
) : ViewModel() {

    private val nowEpochMs = MutableStateFlow(clock.millis())
    private val announcement = MutableStateFlow(Spoken())
    private var lastAlertMatched = false

    private val _uiState = MutableStateFlow(ContractionTimerUiState(zoneId = clock.zone))
    val uiState: StateFlow<ContractionTimerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                userPrefs.contractionSessions,
                userPrefs.contractionAlertRule,
                nowEpochMs,
                announcement,
            ) { sessions, rule, now, note ->
                val current = ContractionStats.currentSession(sessions)
                val entries = current?.entries.orEmpty()
                val active = ContractionStats.activeEntry(sessions)
                val summaries = ContractionStats.summarizeEntries(entries).reversed()
                val oneHour = ContractionStats.oneHourSummary(entries, now)
                val matched = ContractionStats.matchesAlertRule(entries, rule, now)
                val effectiveAnnouncement = if (matched && !lastAlertMatched) {
                    Spoken(res = R.string.pregnancy_alert_matched_spoken)
                } else {
                    note
                }
                lastAlertMatched = matched

                ContractionTimerUiState(
                    isContractionActive = active != null,
                    activeElapsedMs = active?.let { ContractionStats.durationMs(it, now) } ?: 0L,
                    currentSessionEntries = summaries,
                    pastSessions = ContractionStats.pastSessions(sessions),
                    oneHourSummary = oneHour,
                    alertRule = rule,
                    alertRuleMatched = matched,
                    canStartNewSession = active == null && entries.isNotEmpty(),
                    announcement = effectiveAnnouncement,
                    zoneId = clock.zone,
                )
            }.collect { _uiState.value = it }
        }

        viewModelScope.launch {
            while (isActive) {
                nowEpochMs.value = clock.millis()
                delay(250L)
            }
        }
    }

    fun toggleContraction() {
        val now = clock.millis()
        nowEpochMs.value = now
        val wasActive = _uiState.value.isContractionActive
        val activeElapsed = _uiState.value.activeElapsedMs
        viewModelScope.launch(NonCancellable) {
            if (wasActive) {
                userPrefs.stopActiveContraction(now)
                announcement.value = Spoken(
                    res = R.string.pregnancy_contraction_stopped,
                    args = listOf(ContractionStats.formatDurationSpoken(activeElapsed)),
                )
            } else {
                userPrefs.startContraction(now)
                announcement.value = Spoken(res = R.string.pregnancy_contraction_started)
            }
        }
    }

    fun startNewSession() {
        val now = clock.millis()
        nowEpochMs.value = now
        viewModelScope.launch(NonCancellable) {
            userPrefs.startNewContractionSession(now)
            announcement.value = Spoken(res = R.string.pregnancy_new_contraction_session)
        }
    }

    fun saveAlertRule(maxIntervalMinutes: Int, minDurationSeconds: Int, sustainedMinutes: Int) {
        val rule = ContractionAlertRule(
            maxIntervalMinutes = maxIntervalMinutes,
            minDurationSeconds = minDurationSeconds,
            sustainedMinutes = sustainedMinutes,
        )
        viewModelScope.launch(NonCancellable) {
            userPrefs.updateContractionAlertRule(rule)
            announcement.value = Spoken(res = R.string.pregnancy_alert_rule_saved)
        }
    }

    fun clearAlertRule() {
        viewModelScope.launch(NonCancellable) {
            userPrefs.updateContractionAlertRule(null)
            announcement.value = Spoken(res = R.string.pregnancy_alert_rule_cleared)
        }
    }
}
