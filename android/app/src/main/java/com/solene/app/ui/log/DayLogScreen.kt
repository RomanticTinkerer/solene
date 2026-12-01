package com.solene.app.ui.log

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Adjust
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Medication as MedicationIcon
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixOpening
import com.solene.app.domain.model.CervixPosition
import com.solene.app.domain.model.DesireLevel
import com.solene.app.domain.model.Medication
import com.solene.app.domain.model.Exercise
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.PeriodProduct
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.TestResult
import com.solene.app.domain.model.Symptom
import com.solene.app.ui.components.ArticleBottomSheet
import com.solene.app.ui.components.SoleneButtonLarge
import com.solene.app.ui.components.SoleneWavyLoader
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Day log editor — bleeding, temperature, mucus, cervix, mood, pain, desire
 * and a note for one date. Tapping a selected chip again clears it.
 */
@Composable
fun DayLogScreen(
    onDone: () -> Unit,
    viewModel: DayLogViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var activeArticleId by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val articleRepository = remember(context) { ArticleRepository(context) }
    val unsaved = remember(uiState) { viewModel.hasUnsavedChanges() }

    LaunchedEffect(uiState.isDone) {
        if (uiState.isDone) onDone()
    }

    BackHandler(enabled = unsaved) { confirmDiscard = true }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("Your edits to this day have not been saved.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onDone()
                }) { Text("Discard") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") }
            },
        )
    }

    if (uiState.isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SoleneWavyLoader()
        }
        return
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear this day?") },
            text = { Text("Everything logged for this date will be removed.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clear()
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        DateHeader(date = uiState.date, isToday = uiState.isToday, cycleDayNumber = uiState.cycleDayNumber)

        LogSection(
            title = "Bleeding",
            icon = Icons.Outlined.WaterDrop,
            onInfoClick = { activeArticleId = "bleeding" },
        ) {
            ChoiceChips(BleedingIntensity.entries, { it == uiState.bleeding }, viewModel::toggleBleeding)
            if (uiState.bleeding != null || uiState.periodProducts.isNotEmpty()) {
                SubLabel("Products")
                ChoiceChips(PeriodProduct.entries, { it in uiState.periodProducts }, viewModel::togglePeriodProduct)
            }
            if (uiState.showBleedingExclude && uiState.bleeding != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Exclude this bleeding from cycle detection", style = MaterialTheme.typography.bodyLarge)
                        SubLabel("Still shown and exported, but it won't start or lengthen a period")
                    }
                    Switch(
                        checked = uiState.bleedingExcluded,
                        onCheckedChange = viewModel::setBleedingExcluded,
                    )
                }
            }
        }

        LogSection(
            title = "Temperature",
            icon = Icons.Outlined.Thermostat,
            onInfoClick = { activeArticleId = "temperature" },
        ) {
            OutlinedTextField(
                value = uiState.temperature,
                onValueChange = viewModel::setTemperature,
                label = { Text("Basal body temperature") },
                suffix = { Text("°C") },
                singleLine = true,
                isError = uiState.temperatureError != null,
                supportingText = {
                    Text(uiState.temperatureError ?: "Taken right after waking, before getting up")
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            if (uiState.isTemperaturePrefilled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Prefilled from Health Connect",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    TextButton(onClick = viewModel::clearTemperaturePrefill) {
                        Text("Clear")
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Exclude from fertility rules", style = MaterialTheme.typography.bodyLarge)
                    SubLabel("Fever, alcohol, short or broken sleep, or taken at an unusual time")
                }
                Switch(
                    checked = uiState.temperatureExcluded,
                    onCheckedChange = viewModel::setTemperatureExcluded,
                )
            }
        }

        LogSection(
            title = "Cervical mucus",
            icon = Icons.Outlined.Opacity,
            onInfoClick = { activeArticleId = "mucus" },
        ) {
            SubLabel(
                "The most fertile sign of the day. Dry: feels dry. Nothing: no feeling, nothing seen. " +
                    "Moist: feels moist, nothing seen. Egg white includes a slippery feeling.",
            )
            ChoiceChips(MucusQuality.entries, { it == uiState.mucus }, viewModel::toggleMucus)
        }

        LogSection(
            title = "Cervix",
            icon = Icons.Outlined.Adjust,
            onInfoClick = { activeArticleId = "cervix" },
        ) {
            SubLabel("Opening")
            ChoiceChips(CervixOpening.entries, { it == uiState.cervixOpening }, viewModel::toggleCervixOpening)
            SubLabel("Firmness")
            ChoiceChips(CervixFirmness.entries, { it == uiState.cervixFirmness }, viewModel::toggleCervixFirmness)
            SubLabel("Position")
            ChoiceChips(CervixPosition.entries, { it == uiState.cervixPosition }, viewModel::toggleCervixPosition)
        }

        if (DayLogSection.MOOD in uiState.shownSections) {
            LogSection(
                title = "Mood",
                icon = Icons.Outlined.Mood,
                onInfoClick = { activeArticleId = "mood" },
            ) {
                ChoiceChips(Mood.entries, { it in uiState.moods }, viewModel::toggleMood)
            }
        }

        if (DayLogSection.PAIN in uiState.shownSections) {
            LogSection(
                title = "Pain",
                icon = Icons.Outlined.Healing,
                onInfoClick = { activeArticleId = "pain" },
            ) {
                ChoiceChips(PainType.entries, { it in uiState.pain }, viewModel::togglePain)
            }
        }

        if (DayLogSection.SYMPTOMS in uiState.shownSections) {
            LogSection(
                title = "Symptoms",
                icon = Icons.Outlined.MonitorHeart,
                onInfoClick = { activeArticleId = "symptoms" },
            ) {
                ChoiceChips(Symptom.entries, { it in uiState.symptoms }, viewModel::toggleSymptom)
            }
        }

        if (DayLogSection.MEDICATION in uiState.shownSections) {
            LogSection(
                title = "Medication",
                icon = Icons.Outlined.MedicationIcon,
                onInfoClick = { activeArticleId = "medication" },
            ) {
                ChoiceChips(Medication.entries, { it in uiState.medication }, viewModel::toggleMedication)
            }
        }

        if (DayLogSection.DESIRE in uiState.shownSections) {
            LogSection(
                title = "Desire",
                icon = Icons.Outlined.FavoriteBorder,
                onInfoClick = { activeArticleId = "desire" },
            ) {
                ChoiceChips(DesireLevel.entries, { it == uiState.desire }, viewModel::toggleDesire)
            }
        }

        if (DayLogSection.SEX in uiState.shownSections) {
            LogSection(
                title = "Sex",
                icon = Icons.Outlined.People,
                onInfoClick = { activeArticleId = "sex" },
            ) {
                ChoiceChips(SexActivity.entries, { it == uiState.sex }, viewModel::toggleSex)
            }
        }

        if (DayLogSection.TESTS in uiState.shownSections) {
            LogSection(
                title = "Tests",
                icon = Icons.Outlined.Science,
                onInfoClick = { activeArticleId = "tests" },
            ) {
                SubLabel("Ovulation test (LH)")
                ChoiceChips(TestResult.entries, { it == uiState.ovulationTest }, viewModel::toggleOvulationTest)
                SubLabel("Pregnancy test")
                ChoiceChips(TestResult.entries, { it == uiState.pregnancyTest }, viewModel::togglePregnancyTest)
            }
        }

        if (DayLogSection.EXERCISE in uiState.shownSections) {
            LogSection(
                title = "Exercise",
                icon = Icons.Outlined.FitnessCenter,
                onInfoClick = { activeArticleId = "exercise" },
            ) {
                ChoiceChips(Exercise.entries, { it in uiState.exercise }, viewModel::toggleExercise)
            }
        }

        if (DayLogSection.TAGS in uiState.shownSections) {
            LogSection(
                title = "Tags",
                icon = Icons.Outlined.Sell,
                onInfoClick = { activeArticleId = "tags" },
            ) {
                TagEditor(
                    choices = uiState.tagChoices,
                    selected = uiState.tags,
                    draft = uiState.tagDraft,
                    onDraftChange = viewModel::setTagDraft,
                    onToggle = viewModel::toggleTag,
                    onAdd = viewModel::addTag,
                )
            }
        }

        if (DayLogSection.NOTE in uiState.shownSections) {
            LogSection(
                title = "Note",
                icon = Icons.Outlined.EditNote,
                onInfoClick = { activeArticleId = "note" },
            ) {
                OutlinedTextField(
                    value = uiState.note,
                    onValueChange = viewModel::setNote,
                    placeholder = { Text("Anything else about today") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        SoleneButtonLarge(
            onClick = viewModel::save,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Save", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }

        if (uiState.hasSavedEntry) {
            TextButton(
                onClick = { confirmClear = true },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text("Clear this day", color = MaterialTheme.colorScheme.error)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }

    activeArticleId?.let { id ->
        val article = remember(id, articleRepository) { articleRepository.getById(id) }
        ArticleBottomSheet(
            article = article,
            onDismiss = { activeArticleId = null },
        )
    }
}

@Composable
private fun DateHeader(date: LocalDate, isToday: Boolean, cycleDayNumber: Int?) {
    val title = if (isToday) {
        "Today"
    } else {
        date.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault()))
    }
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        cycleDayNumber?.let {
            Text(
                text = "Cycle day $it",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LogSection(
    title: String,
    icon: ImageVector,
    onInfoClick: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onInfoClick) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "About $title",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun SubLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T : Enum<T>> ChoiceChips(
    options: List<T>,
    isSelected: (T) -> Boolean,
    onToggle: (T) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val selected = isSelected(option)
            FilterChip(
                selected = selected,
                onClick = { onToggle(option) },
                label = { Text(option.label()) },
                leadingIcon = if (selected) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
            )
        }
    }
}

/** EGG_WHITE → "Egg white". */
internal fun Enum<*>.label(): String = when (this) {
    Mood.UNMOTIVATED -> "Low motivation"
    else -> name.lowercase(Locale.ROOT).replace('_', ' ').replaceFirstChar { it.titlecase(Locale.ROOT) }
}

/** The user's own tags as chips, plus a field to add a new one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagEditor(
    choices: List<String>,
    selected: Set<String>,
    draft: String,
    onDraftChange: (String) -> Unit,
    onToggle: (String) -> Unit,
    onAdd: () -> Unit,
) {
    if (choices.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { tag ->
                val isSelected = tag in selected
                FilterChip(
                    selected = isSelected,
                    onClick = { onToggle(tag) },
                    label = { Text(tag) },
                    leadingIcon = if (isSelected) {
                        { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else {
                        null
                    },
                )
            }
        }
    }
    OutlinedTextField(
        value = draft,
        onValueChange = onDraftChange,
        label = { Text("Add tag") },
        placeholder = { Text("Like travel or gym") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onAdd() }),
        trailingIcon = {
            IconButton(onClick = onAdd, enabled = draft.isNotBlank()) {
                Icon(Icons.Filled.Add, contentDescription = "Add tag")
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
