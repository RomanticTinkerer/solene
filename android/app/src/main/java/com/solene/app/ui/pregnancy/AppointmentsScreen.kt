package com.solene.app.ui.pregnancy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.R
import com.solene.app.data.datastore.Appointment
import com.solene.app.data.pregnancy.APPOINTMENT_NOTE_MAX
import com.solene.app.data.pregnancy.APPOINTMENT_QUESTION_MAX
import com.solene.app.data.pregnancy.APPOINTMENT_TITLE_MAX
import com.solene.app.ui.components.ExpressiveCard
import com.solene.app.ui.components.SoleneDatePickerDialog
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Next visit on pregnancy home. Hidden when there isn't one. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NextAppointmentCard(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AppointmentsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    val next = state.upcoming.firstOrNull() ?: return
    val context = LocalContext.current
    Column(modifier) {
        ExpressiveCard(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            icon = Icons.Outlined.Event,
            iconShape = MaterialShapes.Cookie4Sided.toShape(),
            overline = stringResource(R.string.pregnancy_next_appointment),
            title = next.title,
            onClick = onOpen,
        ) {
            Text(appointmentWhen(next), style = MaterialTheme.typography.bodyLarge)
            next.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (state.openQuestionCount > 0) {
                Text(openQuestionText(state.openQuestionCount), style = MaterialTheme.typography.bodyMedium)
            }
        }
        TextButton(onClick = {
            viewModel.noteCalendarResult(addAppointmentToCalendar(context, next, state.zoneId))
        }) {
            Text(stringResource(R.string.pregnancy_add_to_calendar))
        }
        Text(
            text = state.calendarMessage ?: stringResource(R.string.pregnancy_calendar_sets_reminder),
            style = MaterialTheme.typography.bodySmall,
            color = if (state.calendarMessage != null) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Spacer(Modifier.height(28.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AppointmentsScreen(
    viewModel: AppointmentsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var draft by rememberSaveable(stateSaver = DraftSaver) { mutableStateOf<Draft?>(null) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by rememberSaveable { mutableStateOf<String?>(null) }
    var questionText by rememberSaveable { mutableStateOf("") }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    val editing = draft
    if (editing != null && pickingDate) {
        SoleneDatePickerDialog(
            initialDate = editing.date,
            confirmLabel = stringResource(R.string.pregnancy_save),
            onDateSelected = {
                draft = editing.copy(date = it)
                pickingDate = false
            },
            onDismiss = { pickingDate = false },
        )
    } else if (editing != null && pickingTime) {
        TimeDialog(
            initialMinutes = editing.timeMinutes,
            onTime = {
                draft = editing.copy(timeMinutes = it)
                pickingTime = false
            },
            onDismiss = { pickingTime = false },
        )
    } else if (editing != null) {
        AppointmentDialog(
            draft = editing,
            onChange = { draft = it },
            onPickDate = { pickingDate = true },
            onPickTime = { pickingTime = true },
            onSave = {
                viewModel.saveAppointment(editing.id, editing.date, editing.timeMinutes, editing.title, editing.note)
                draft = null
            },
            onDismiss = { draft = null },
        )
    }

    pendingDelete?.let { id ->
        val title = (state.upcoming + state.past).firstOrNull { it.id == id }?.title
            ?: stringResource(R.string.pregnancy_this_appointment)
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.pregnancy_delete_appointment)) },
            text = { Text(title) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteAppointment(id)
                    pendingDelete = null
                }) { Text(stringResource(R.string.pregnancy_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.pregnancy_cancel)) }
            },
        )
    }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.calendarMessage) {
        state.calendarMessage?.let {
            snackbar.showSnackbar(it)
            viewModel.noteCalendarResult(null)
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "intro") {
                Text(
                    text = stringResource(R.string.pregnancy_calendar_handoff),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item(key = "add") {
                FilledTonalButton(onClick = {
                    draft = Draft(id = null, date = state.today, timeMinutes = null, title = "", note = "")
                }) {
                    Text(stringResource(R.string.pregnancy_add_appointment))
                }
            }
            item(key = "upcoming_heading") { SectionHeading(stringResource(R.string.pregnancy_upcoming)) }
            if (state.upcoming.isEmpty()) {
                item(key = "upcoming_empty") { EmptyLine(stringResource(R.string.pregnancy_no_upcoming)) }
            } else {
                items(state.upcoming, key = { "visit-${it.id}" }) { appointment ->
                    AppointmentCard(
                        appointment = appointment,
                        onEdit = { draft = appointment.toDraft() },
                        onDelete = { pendingDelete = appointment.id },
                        onCalendar = {
                            viewModel.noteCalendarResult(addAppointmentToCalendar(context, appointment, state.zoneId))
                        },
                    )
                }
            }
            item(key = "past_heading") { SectionHeading(stringResource(R.string.pregnancy_past)) }
            if (state.past.isEmpty()) {
                item(key = "past_empty") { EmptyLine(stringResource(R.string.pregnancy_nothing_past)) }
            } else {
                items(state.past, key = { "visit-${it.id}" }) { appointment ->
                    AppointmentCard(
                        appointment = appointment,
                        onEdit = { draft = appointment.toDraft() },
                        onDelete = { pendingDelete = appointment.id },
                        onCalendar = {
                            viewModel.noteCalendarResult(addAppointmentToCalendar(context, appointment, state.zoneId))
                        },
                    )
                }
            }
            item(key = "questions_heading") {
                SectionHeading(stringResource(R.string.pregnancy_questions_heading))
                Text(
                    text = if (state.questions.isEmpty()) {
                        stringResource(R.string.pregnancy_questions_add_one)
                    } else {
                        openQuestionText(state.openQuestionCount)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item(key = "question_add") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = questionText,
                        onValueChange = { questionText = it.take(APPOINTMENT_QUESTION_MAX) },
                        label = { Text(stringResource(R.string.pregnancy_question)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = {
                            viewModel.addQuestion(questionText)
                            questionText = ""
                        },
                        enabled = questionText.isNotBlank(),
                    ) { Text(stringResource(R.string.pregnancy_add)) }
                }
            }
            items(state.questions, key = { "question-${it.id}" }) { question ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = question.asked,
                        onCheckedChange = { viewModel.setQuestionAsked(question.id, it) },
                        modifier = Modifier.semantics { contentDescription = question.text },
                    )
                    Text(
                        text = question.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (question.asked) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { viewModel.deleteQuestion(question.id) }) {
                        Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.pregnancy_delete_question))
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun EmptyLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppointmentCard(
    appointment: Appointment,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCalendar: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = PregnancyCardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(appointment.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(appointmentWhen(appointment), style = MaterialTheme.typography.bodyMedium)
            appointment.note?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onEdit) { Text(stringResource(R.string.pregnancy_edit)) }
                TextButton(onClick = onDelete) { Text(stringResource(R.string.pregnancy_delete)) }
                TextButton(onClick = onCalendar) { Text(stringResource(R.string.pregnancy_add_to_calendar)) }
            }
        }
    }
}

@Composable
private fun AppointmentDialog(
    draft: Draft,
    onChange: (Draft) -> Unit,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dateText = draft.date.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))
    val timeText = draft.timeMinutes?.let { minutes ->
        LocalTime.of(minutes / 60, minutes % 60).format(DateTimeFormatter.ofPattern("h:mm a"))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (draft.id == null) {
                    stringResource(R.string.pregnancy_new_appointment)
                } else {
                    stringResource(R.string.pregnancy_edit_appointment)
                },
            )
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = draft.title.isNotBlank()) { Text(stringResource(R.string.pregnancy_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.pregnancy_cancel)) } },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draft.title,
                    onValueChange = { onChange(draft.copy(title = it.take(APPOINTMENT_TITLE_MAX))) },
                    label = { Text(stringResource(R.string.pregnancy_title)) },
                    placeholder = { Text(stringResource(R.string.pregnancy_title_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = onPickDate) { Text(dateText) }
                Row {
                    TextButton(onClick = onPickTime) { Text(timeText ?: stringResource(R.string.pregnancy_add_time)) }
                    if (timeText != null) {
                        TextButton(onClick = { onChange(draft.copy(timeMinutes = null)) }) { Text(stringResource(R.string.pregnancy_no_time)) }
                    }
                }
                OutlinedTextField(
                    value = draft.note,
                    onValueChange = { onChange(draft.copy(note = it.take(APPOINTMENT_NOTE_MAX))) },
                    label = { Text(stringResource(R.string.pregnancy_note)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initialMinutes: Int?, onTime: (Int) -> Unit, onDismiss: () -> Unit) {
    val start = initialMinutes ?: 9 * 60
    val picker = rememberTimePickerState(initialHour = start / 60, initialMinute = start % 60)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pregnancy_time)) },
        text = { TimePicker(state = picker) },
        confirmButton = {
            TextButton(onClick = { onTime(picker.hour * 60 + picker.minute) }) { Text(stringResource(R.string.pregnancy_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.pregnancy_cancel)) } },
    )
}

private data class Draft(
    val id: String?,
    val date: LocalDate,
    val timeMinutes: Int?,
    val title: String,
    val note: String,
)

private val DraftSaver = listSaver<Draft?, Any?>(
    save = { draft -> draft?.run { listOf(id, date.toString(), timeMinutes, title, note) }.orEmpty() },
    restore = { Draft(it[0] as String?, LocalDate.parse(it[1] as String), it[2] as Int?, it[3] as String, it[4] as String) },
)

@Composable
private fun openQuestionText(count: Int): String = when (count) {
    0 -> stringResource(R.string.pregnancy_questions_all_asked)
    else -> pluralStringResource(R.plurals.pregnancy_questions_left, count, count)
}

private fun Appointment.toDraft() = Draft(
    id = id,
    date = runCatching { LocalDate.parse(date) }.getOrElse { LocalDate.now() },
    timeMinutes = timeMinutes,
    title = title,
    note = note.orEmpty(),
)
