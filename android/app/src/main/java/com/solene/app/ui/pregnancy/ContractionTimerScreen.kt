package com.solene.app.ui.pregnancy

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.R
import com.solene.app.data.datastore.ContractionAlertRule
import com.solene.app.data.datastore.ContractionSession
import com.solene.app.data.pregnancy.ContractionStats
import com.solene.app.text.resText
import com.solene.app.ui.components.FitText
import kotlinx.coroutines.launch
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

    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val alertText = uiState.alertRule?.let { stringResource(R.string.pregnancy_alert_matched) + ". " + alertDetail(it) }
    var alerted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(uiState.alertRuleMatched) {
        val turnedOn = uiState.alertRuleMatched && !alerted
        alerted = uiState.alertRuleMatched
        if (turnedOn) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            // A live region speaks when its text changes, not when it first shows up.
            @Suppress("DEPRECATION")
            view.announceForAccessibility(alertText)
            listState.animateScrollToItem(0)
        }
    }

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val undo = stringResource(R.string.calendar_undo)
    val contractionDeleted = stringResource(R.string.pregnancy_contraction_deleted)
    val sessionDeleted = stringResource(R.string.pregnancy_session_deleted)
    fun delete(part: ContractionSession, message: String) {
        viewModel.delete(part)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(message, actionLabel = undo, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete(part)
        }
    }

    var showRuleDialog by rememberSaveable { mutableStateOf(false) }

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
    val datedTimeFormatter = remember(uiState.zoneId) {
        DateTimeFormatter.ofPattern("MMM d, h:mm:ss a").withZone(uiState.zoneId)
    }
    val sessionDateFormatter = remember(uiState.zoneId) {
        DateTimeFormatter.ofPattern("MMM d, h:mm a").withZone(uiState.zoneId)
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "hero_timer") {
                HeroTimerCard(
                    isActive = uiState.isContractionActive,
                    elapsedMs = uiState.activeElapsedMs,
                    announcement = uiState.announcement,
                    onToggle = viewModel::toggleContraction,
                )
            }

            // Below the timer, so the list doesn't keep it out of sight above the top edge.
            if (uiState.alertRuleMatched && uiState.alertRule != null) {
                item(key = "alert_banner") {
                    AlertMatchedCard(rule = uiState.alertRule!!)
                }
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
                        text = stringResource(R.string.pregnancy_current_session),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    if (uiState.canStartNewSession) {
                        TextButton(
                            onClick = viewModel::startNewSession,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(stringResource(R.string.pregnancy_new_session))
                        }
                    }
                }
            }

            if (uiState.currentSessionEntries.isEmpty()) {
                item(key = "no_entries") {
                    Text(
                        text = stringResource(R.string.pregnancy_no_contractions),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                val total = uiState.currentSessionEntries.size
                itemsIndexed(
                    items = uiState.currentSessionEntries,
                    key = { index, item -> "${total - index}:${item.entry.startEpochMs}" },
                ) { index, summary ->
                    val day = Instant.ofEpochMilli(summary.entry.startEpochMs).atZone(uiState.zoneId).toLocalDate()
                    ContractionRowCard(
                        number = total - index,
                        summary = summary,
                        timeFormatter = if (day == uiState.today) timeFormatter else datedTimeFormatter,
                        onDelete = {
                            uiState.currentSession?.let { delete(it.copy(entries = listOf(summary.entry)), contractionDeleted) }
                        },
                    )
                }
            }

            if (uiState.pastSessions.isNotEmpty()) {
                item(key = "past_sessions_header") {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.pregnancy_past_sessions),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                items(
                    items = uiState.pastSessions,
                    key = { it.id },
                ) { session ->
                    PastContractionSessionCard(
                        startedAtEpochMs = session.startedAtEpochMs,
                        count = session.entries.size,
                        dateFormatter = sessionDateFormatter,
                        onDelete = { delete(session, sessionDeleted) },
                    )
                }
            }

            item(key = "disclaimer") {
                Text(
                    text = stringResource(R.string.pregnancy_contraction_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun alertDetail(rule: ContractionAlertRule) = stringResource(
    R.string.pregnancy_alert_matched_detail,
    rule.maxIntervalMinutes,
    rule.minDurationSeconds,
    rule.sustainedMinutes,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AlertMatchedCard(rule: ContractionAlertRule) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = PregnancyCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            PregnancyShapeBadge(
                icon = Icons.Outlined.NotificationsActive,
                shape = MaterialShapes.SoftBurst.toShape(),
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.pregnancy_alert_matched),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = alertDetail(rule),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HeroTimerCard(
    isActive: Boolean,
    elapsedMs: Long,
    announcement: Spoken,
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
    val spokenDuration = resText(ContractionStats.formatDurationSpoken(elapsedMs))
    val clockDescription = if (isActive) {
        stringResource(R.string.pregnancy_elapsed, spokenDuration)
    } else {
        stringResource(R.string.pregnancy_timer_ready)
    }
    val toggleDescription = if (isActive) {
        stringResource(R.string.pregnancy_stop_contraction)
    } else {
        stringResource(R.string.pregnancy_start_contraction)
    }
    val statusText = if (announcement.isEmpty) {
        if (isActive) stringResource(R.string.pregnancy_screen_stays_on) else stringResource(R.string.pregnancy_tap_to_start_contraction)
    } else {
        announcement.resolve()
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(pregnancySizeSpring()),
        shape = PregnancyCardShape,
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
                text = if (isActive) stringResource(R.string.pregnancy_contraction_active) else stringResource(R.string.pregnancy_ready),
                style = MaterialTheme.typography.labelLarge,
                color = contentColor.copy(alpha = 0.8f),
            )
            Spacer(modifier = Modifier.height(8.dp))
            FitText(
                text = resText(formattedClock),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 56.sp,
                    lineHeight = 64.sp,
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.Bold,
                color = contentColor,
                modifier = Modifier.semantics { contentDescription = clockDescription },
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(modifier = Modifier.height(22.dp))
            PregnancyHeroButton(
                onClick = onToggle,
                polygon = if (isActive) MaterialShapes.SoftBurst else MaterialShapes.Cookie12Sided,
                containerColor = if (isActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                contentColor = if (isActive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.semantics { contentDescription = toggleDescription },
            ) {
                Icon(
                    imageVector = if (isActive) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                )
                Spacer(modifier = Modifier.height(4.dp))
                FitText(
                    text = if (isActive) stringResource(R.string.pregnancy_stop) else stringResource(R.string.pregnancy_start),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OneHourSummaryCard(summary: ContractionStats.OneHourSummary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = PregnancyCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PregnancyShapeBadge(
                    icon = Icons.Outlined.Timer,
                    shape = MaterialShapes.Clover4Leaf.toShape(),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    size = 38.dp,
                )
                Text(
                    text = stringResource(R.string.pregnancy_last_hour),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { heading() },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricColumn(
                    label = stringResource(R.string.pregnancy_count),
                    value = "${summary.count}",
                    modifier = Modifier.weight(1f),
                )
                MetricColumn(
                    label = stringResource(R.string.pregnancy_avg_duration),
                    value = summary.averageDurationMs?.let { resText(ContractionStats.formatDurationWords(it)) }
                        ?: stringResource(R.string.pregnancy_metric_empty),
                    modifier = Modifier.weight(1f),
                )
                MetricColumn(
                    label = stringResource(R.string.pregnancy_avg_interval),
                    value = summary.averageIntervalMs?.let { resText(ContractionStats.formatDurationWords(it)) }
                        ?: stringResource(R.string.pregnancy_metric_empty),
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
        FitText(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun AlertRuleCard(
    rule: ContractionAlertRule?,
    onEditClick: () -> Unit,
    onClearClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(pregnancySizeSpring()),
        shape = PregnancyCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PregnancyShapeBadge(
                    icon = Icons.Outlined.NotificationsActive,
                    shape = MaterialShapes.Sunny.toShape(),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    size = 38.dp,
                )
                Text(
                    text = stringResource(R.string.pregnancy_custom_alert),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() },
                )
            }
            Text(
                text = if (rule != null) {
                    stringResource(
                        R.string.pregnancy_alert_rule_set,
                        rule.maxIntervalMinutes,
                        rule.minDurationSeconds,
                        rule.sustainedMinutes,
                    )
                } else {
                    stringResource(R.string.pregnancy_alert_rule_empty)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onEditClick,
                    shape = PregnancyPillShape,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(if (rule != null) stringResource(R.string.pregnancy_edit_rule) else stringResource(R.string.pregnancy_set_alert_rule))
                }
                if (rule != null) {
                    TextButton(
                        onClick = onClearClick,
                        shape = PregnancyPillShape,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(stringResource(R.string.pregnancy_clear))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ContractionRowCard(
    number: Int,
    summary: ContractionStats.ContractionSummary,
    timeFormatter: DateTimeFormatter,
    onDelete: () -> Unit,
) {
    val startLabel = timeFormatter.format(Instant.ofEpochMilli(summary.entry.startEpochMs))
    val durationLabel = summary.durationMs?.let { resText(ContractionStats.formatDurationWords(it)) }
        ?: stringResource(R.string.pregnancy_contraction_active_word)
    val intervalLabel = summary.intervalFromPreviousMs?.let {
        stringResource(R.string.pregnancy_interval, resText(ContractionStats.formatDurationWords(it)))
    } ?: stringResource(R.string.pregnancy_first_in_session)
    val isActive = summary.durationMs == null

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = PregnancyCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(MaterialShapes.Cookie4Sided.toShape())
                    .background(
                        if (isActive) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.primaryContainer,
                    )
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                FitText(
                    text = stringResource(R.string.pregnancy_contraction_number, number),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isActive) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = startLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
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
                fontWeight = FontWeight.Bold,
                color = if (isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            if (!isActive) DeleteButton(stringResource(R.string.pregnancy_delete_contraction), onDelete)
        }
    }
}

@Composable
private fun DeleteButton(description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Outlined.Delete, contentDescription = description, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PastContractionSessionCard(
    startedAtEpochMs: Long,
    count: Int,
    dateFormatter: DateTimeFormatter,
    onDelete: () -> Unit,
) {
    val countLabel = pluralStringResource(R.plurals.pregnancy_contraction_count, count, count)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = PregnancyCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PregnancyShapeBadge(
                icon = Icons.Outlined.History,
                shape = MaterialShapes.Bun.toShape(),
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                text = dateFormatter.format(Instant.ofEpochMilli(startedAtEpochMs)),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = countLabel,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            DeleteButton(stringResource(R.string.pregnancy_delete_session), onDelete)
        }
    }
}

@Composable
private fun AlertRuleDialog(
    initialRule: ContractionAlertRule?,
    onSave: (Int, Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var intervalText by rememberSaveable { mutableStateOf(initialRule?.maxIntervalMinutes?.toString().orEmpty()) }
    var durationText by rememberSaveable { mutableStateOf(initialRule?.minDurationSeconds?.toString().orEmpty()) }
    var sustainedText by rememberSaveable { mutableStateOf(initialRule?.sustainedMinutes?.toString().orEmpty()) }

    val interval = intervalText.toIntOrNull()?.takeIf { it > 0 }
    val duration = durationText.toIntOrNull()?.takeIf { it > 0 }
    val sustained = sustainedText.toIntOrNull()?.takeIf { it > 0 }
    val valid = interval != null && duration != null && sustained != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pregnancy_custom_alert)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.pregnancy_alert_rule_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = intervalText,
                    onValueChange = { intervalText = it.filter(Char::isDigit).take(3) },
                    label = { Text(stringResource(R.string.pregnancy_max_interval)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = durationText,
                    onValueChange = { durationText = it.filter(Char::isDigit).take(3) },
                    label = { Text(stringResource(R.string.pregnancy_min_duration)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = sustainedText,
                    onValueChange = { sustainedText = it.filter(Char::isDigit).take(3) },
                    label = { Text(stringResource(R.string.pregnancy_sustained_for)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (valid) onSave(interval!!, duration!!, sustained!!) },
                enabled = valid,
            ) {
                Text(stringResource(R.string.pregnancy_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.pregnancy_cancel))
            }
        },
    )
}
