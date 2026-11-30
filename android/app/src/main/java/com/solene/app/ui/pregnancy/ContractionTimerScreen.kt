package com.solene.app.ui.pregnancy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.datastore.ContractionAlertRule
import com.solene.app.data.pregnancy.ContractionStats
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun ContractionTimerScreen(
    viewModel: ContractionTimerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val view = LocalView.current
    DisposableEffect(uiState.isContractionActive) {
        view.keepScreenOn = uiState.isContractionActive
        onDispose { view.keepScreenOn = false }
    }

    var showRuleDialog by remember { mutableStateOf(false) }

    if (showRuleDialog) {
        AlertRuleDialog(
            initialRule = uiState.alertRule,
            onSave = { x, y, z ->
                viewModel.saveAlertRule(x, y, z)
                showRuleDialog = false
            },
            onDismiss = { showRuleDialog = false },
        )
    }

    val timeFormatter = remember(uiState.zoneId) {
        DateTimeFormatter.ofPattern("h:mm:ss a").withZone(uiState.zoneId)
    }
    val sessionDateFormatter = remember(uiState.zoneId) {
        DateTimeFormatter.ofPattern("MMM d, h:mm a").withZone(uiState.zoneId)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (uiState.alertRuleMatched && uiState.alertRule != null) {
            item(key = "alert_banner") {
                AlertMatchedCard(rule = uiState.alertRule!!)
            }
        }

        item(key = "hero_timer") {
            HeroTimerCard(
                isActive = uiState.isContractionActive,
                elapsedMs = uiState.activeElapsedMs,
                announcement = uiState.announcement,
                onToggle = viewModel::toggleContraction,
            )
        }

        item(key = "one_hour_summary") {
            OneHourSummaryCard(summary = uiState.oneHourSummary)
        }

        item(key = "alert_rule") {
            AlertRuleCard(
                rule = uiState.alertRule,
                onEditClick = { showRuleDialog = true },
                onClearClick = viewModel::clearAlertRule,
            )
        }

        item(key = "current_session_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Current session",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() },
                )
                if (uiState.canStartNewSession) {
                    TextButton(
                        onClick = viewModel::startNewSession,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("New session")
                    }
                }
            }
        }

        if (uiState.currentSessionEntries.isEmpty()) {
            item(key = "no_entries") {
                Text(
                    text = "No contractions logged in this session.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val total = uiState.currentSessionEntries.size
            itemsIndexed(
                items = uiState.currentSessionEntries,
                key = { _, item -> item.entry.startEpochMs },
            ) { index, summary ->
                ContractionRowCard(
                    number = total - index,
                    summary = summary,
                    timeFormatter = timeFormatter,
                )
            }
        }

        if (uiState.pastSessions.isNotEmpty()) {
            item(key = "past_sessions_header") {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Past sessions",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() },
                )
            }
            item(key = "past_sessions_list") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                ) {
                    Column {
                        uiState.pastSessions.forEachIndexed { index, session ->
                            val count = session.entries.size
                            val noun = if (count == 1) "contraction" else "contractions"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = sessionDateFormatter.format(Instant.ofEpochMilli(session.startedAtEpochMs)),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = "$count $noun",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (index < uiState.pastSessions.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "disclaimer") {
            Text(
                text = "Personal log, not medical advice. Contact your midwife or doctor with questions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun AlertMatchedCard(rule: ContractionAlertRule) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Assertive },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Outlined.NotificationsActive,
                contentDescription = null,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Alert rule matched",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Contractions are <= ${rule.maxIntervalMinutes} min apart, lasting >= ${rule.minDurationSeconds} sec, for ${rule.sustainedMinutes} min. Contact your midwife or doctor.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun HeroTimerCard(
    isActive: Boolean,
    elapsedMs: Long,
    announcement: String,
    onToggle: () -> Unit,
) {
    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (isActive) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val formattedClock = ContractionStats.formatTimerClock(elapsedMs)
    val statusText = announcement.ifEmpty {
        if (isActive) "Screen stays on while timing" else "Tap below when a contraction starts"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = if (isActive) "Contraction active" else "Ready",
                style = MaterialTheme.typography.labelLarge,
                color = contentColor.copy(alpha = 0.8f),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = formattedClock,
                style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.semantics {
                    contentDescription = if (isActive) {
                        "Elapsed time ${ContractionStats.formatDurationWords(elapsedMs)}"
                    } else {
                        "Timer ready"
                    }
                },
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onToggle,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .semantics {
                        contentDescription = if (isActive) {
                            "Stop contraction"
                        } else {
                            "Start contraction"
                        }
                    },
                shape = MaterialTheme.shapes.extraLarge,
                colors = if (isActive) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Icon(
                    imageVector = if (isActive) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isActive) "Stop contraction" else "Start contraction",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun OneHourSummaryCard(summary: ContractionStats.OneHourSummary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Last hour",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MetricColumn(
                    label = "Count",
                    value = "${summary.count}",
                    modifier = Modifier.weight(1f),
                )
                MetricColumn(
                    label = "Avg duration",
                    value = summary.averageDurationMs?.let { ContractionStats.formatDurationWords(it) } ?: "--",
                    modifier = Modifier.weight(1f),
                )
                MetricColumn(
                    label = "Avg interval",
                    value = summary.averageIntervalMs?.let { ContractionStats.formatDurationWords(it) } ?: "--",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MetricColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AlertRuleCard(
    rule: ContractionAlertRule?,
    onEditClick: () -> Unit,
    onClearClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Custom alert rule",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = if (rule != null) {
                    "Alert me when contractions are <= ${rule.maxIntervalMinutes} min apart, lasting >= ${rule.minDurationSeconds} sec, for ${rule.sustainedMinutes} min."
                } else {
                    "Optional. Enter what your midwife or doctor advised."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onEditClick,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(if (rule != null) "Edit rule" else "Set alert rule")
                }
                if (rule != null) {
                    TextButton(
                        onClick = onClearClick,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Clear")
                    }
                }
            }
        }
    }
}

@Composable
private fun ContractionRowCard(
    number: Int,
    summary: ContractionStats.ContractionSummary,
    timeFormatter: DateTimeFormatter,
) {
    val startLabel = timeFormatter.format(Instant.ofEpochMilli(summary.entry.startEpochMs))
    val durationLabel = summary.durationMs?.let { ContractionStats.formatDurationWords(it) } ?: "Active"
    val intervalLabel = summary.intervalFromPreviousMs?.let {
        "Interval ${ContractionStats.formatDurationWords(it)}"
    } ?: "First in session"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "#$number  $startLabel",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = intervalLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = durationLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (summary.durationMs == null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

@Composable
private fun AlertRuleDialog(
    initialRule: ContractionAlertRule?,
    onSave: (Int, Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var intervalText by remember { mutableStateOf(initialRule?.maxIntervalMinutes?.toString().orEmpty()) }
    var durationText by remember { mutableStateOf(initialRule?.minDurationSeconds?.toString().orEmpty()) }
    var sustainedText by remember { mutableStateOf(initialRule?.sustainedMinutes?.toString().orEmpty()) }

    val interval = intervalText.toIntOrNull()?.takeIf { it > 0 }
    val duration = durationText.toIntOrNull()?.takeIf { it > 0 }
    val sustained = sustainedText.toIntOrNull()?.takeIf { it > 0 }
    val valid = interval != null && duration != null && sustained != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom alert rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter what your midwife or doctor advised. Solene ships no built-in clinical rule.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = intervalText,
                    onValueChange = { intervalText = it.filter(Char::isDigit).take(3) },
                    label = { Text("Max interval (minutes apart)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = durationText,
                    onValueChange = { durationText = it.filter(Char::isDigit).take(3) },
                    label = { Text("Min duration (seconds)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = sustainedText,
                    onValueChange = { sustainedText = it.filter(Char::isDigit).take(3) },
                    label = { Text("Sustained for (minutes)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (valid) onSave(interval!!, duration!!, sustained!!) },
                enabled = valid,
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
