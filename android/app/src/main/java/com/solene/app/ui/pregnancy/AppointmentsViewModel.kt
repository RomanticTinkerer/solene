package com.solene.app.ui.pregnancy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.data.datastore.Appointment
import com.solene.app.data.datastore.AppointmentQuestion
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.pregnancy.Appointments
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject

data class AppointmentsUiState(
    val today: LocalDate = LocalDate.now(),
    val upcoming: List<Appointment> = emptyList(),
    val past: List<Appointment> = emptyList(),
    val questions: List<AppointmentQuestion> = emptyList(),
    val openQuestionCount: Int = 0,
    val calendarMessage: String? = null,
    val zoneId: ZoneId = ZoneId.systemDefault(),
)

@HiltViewModel
class AppointmentsViewModel @Inject constructor(
    private val userPrefs: UserPreferencesRepository,
    private val clock: Clock,
) : ViewModel() {

    private val refreshedAt = MutableStateFlow(clock.millis())
    private val calendarMessage = MutableStateFlow<String?>(null)
    private val _uiState = MutableStateFlow(AppointmentsUiState(zoneId = clock.zone))
    val uiState: StateFlow<AppointmentsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                userPrefs.shownAppointments,
                userPrefs.shownAppointmentQuestions,
                refreshedAt,
                calendarMessage,
            ) { appointments, questions, _, message ->
                val today = LocalDate.now(clock)
                val now = LocalTime.now(clock)
                AppointmentsUiState(
                    today = today,
                    upcoming = Appointments.upcoming(appointments, today, now.hour * 60 + now.minute),
                    past = Appointments.past(appointments, today, now.hour * 60 + now.minute),
                    questions = questions,
                    openQuestionCount = Appointments.openCount(questions),
                    calendarMessage = message,
                    zoneId = clock.zone,
                )
            }.collect { _uiState.value = it }
        }
    }

    fun refresh() {
        refreshedAt.value = clock.millis()
    }

    fun saveAppointment(id: String?, date: LocalDate, timeMinutes: Int?, title: String, note: String) {
        viewModelScope.launch {
            userPrefs.saveAppointment(
                Appointment(
                    id = id ?: UUID.randomUUID().toString(),
                    date = date.toString(),
                    timeMinutes = timeMinutes,
                    title = title,
                    note = note,
                ),
            )
        }
    }

    fun deleteAppointment(id: String) {
        viewModelScope.launch { userPrefs.deleteAppointment(id) }
    }

    fun addQuestion(text: String) {
        viewModelScope.launch {
            userPrefs.saveQuestion(AppointmentQuestion(id = UUID.randomUUID().toString(), text = text))
        }
    }

    fun setQuestionAsked(id: String, asked: Boolean) {
        viewModelScope.launch { userPrefs.setQuestionAsked(id, asked) }
    }

    fun deleteQuestion(id: String) {
        viewModelScope.launch { userPrefs.deleteQuestion(id) }
    }

    fun noteCalendarResult(message: String?) {
        calendarMessage.value = message
    }
}
