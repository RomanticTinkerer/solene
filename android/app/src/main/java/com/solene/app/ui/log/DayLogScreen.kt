package com.solene.app.ui.log

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Adjust
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.Medication as MedicationIcon
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PregnantWoman
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.domain.model.CervixFirmness
import com.solene.app.domain.model.CervixOpening
import com.solene.app.domain.model.CervixPosition
import com.solene.app.domain.model.DesireLevel
import com.solene.app.domain.model.Exercise
import com.solene.app.domain.model.Medication
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.PregnancySymptom
import com.solene.app.domain.model.PeriodProduct
import com.solene.app.domain.model.SexActivity
import com.solene.app.domain.model.Symptom
import com.solene.app.domain.model.TestResult
import com.solene.app.ui.components.ArticleBottomSheet
import com.solene.app.ui.components.SoleneWavyLoader
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Day log editor for bleeding, temperature, mucus, cervix, mood, pain, desire,
 * tags, and notes on one date. Tapping a selected chip again clears it.
 */
@Composable
fun DayLogScreen(
    onDone: () -> Unit,
    viewModel: DayLogViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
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
            text = { Text("You haven't saved your changes to this day.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    viewModel.discard()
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
            text = { Text("This removes everything you logged for this day.") },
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

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DateHeader(
                date = uiState.date,
                isToday = uiState.isToday,
                cycleDayNumber = uiState.cycleDayNumber,
            )

            LogSection(
                title = "Bleeding",
                icon = Icons.Outlined.WaterDrop,
                key = LogSectionKey.BLEEDING,
                onInfoClick = { activeArticleId = "bleeding" },
            ) { style ->
                ConnectedBleedingChoice(
                    selected = uiState.bleeding,
                    style = style,
                    onToggle = viewModel::toggleBleeding,
                )
                if (uiState.bleeding != null || uiState.periodProducts.isNotEmpty()) {
                    SubLabel("Products")
                    ExpressiveChoiceChips(
                        options = PeriodProduct.entries,
                        isSelected = { it in uiState.periodProducts },
                        style = style,
                        onToggle = viewModel::togglePeriodProduct,
                    )
                }
                if (uiState.showBleedingExclude && uiState.bleeding != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = uiState.bleedingExcluded,
                                role = Role.Switch,
                                onValueChange = viewModel::setBleedingExcluded,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Exclude this bleeding from cycle detection", style = MaterialTheme.typography.bodyLarge)
                            SubLabel("Still shown and exported, but it won't start or lengthen a period")
                        }
                        Switch(
                            checked = uiState.bleedingExcluded,
                            onCheckedChange = null,
                        )
                    }
                }
            }

            LogSection(
                title = "Temperature",
                icon = Icons.Outlined.Thermostat,
                key = LogSectionKey.TEMPERATURE,
                onInfoClick = { activeArticleId = "temperature" },
            ) {
                OutlinedTextField(
                    value = uiState.temperature,
                    onValueChange = viewModel::setTemperature,
                    label = { Text("Basal body temperature") },
                    suffix = { Text(uiState.temperatureUnit.symbol) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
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
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = viewModel::clearTemperaturePrefill) {
                            Text("Clear")
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = uiState.temperatureExcluded,
                            role = Role.Switch,
                            onValueChange = viewModel::setTemperatureExcluded,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Exclude from fertility rules", style = MaterialTheme.typography.bodyLarge)
                        SubLabel("Fever, alcohol, short or broken sleep, or taken at an unusual time")
                    }
                    Switch(
                        checked = uiState.temperatureExcluded,
                        onCheckedChange = null,
                    )
                }
            }

            LogSection(
                title = "Cervical mucus",
                icon = Icons.Outlined.Opacity,
                key = LogSectionKey.MUCUS,
                onInfoClick = { activeArticleId = "mucus" },
            ) { style ->
                SubLabel(
                    "Pick the most fertile sign you noticed today. Dry: feels dry. Nothing: no feeling, nothing seen. " +
                        "Moist: feels moist, nothing seen. Egg white includes a slippery feeling.",
                )
                ExpressiveChoiceChips(MucusQuality.entries, { it == uiState.mucus }, style, viewModel::toggleMucus)
            }

            LogSection(
                title = "Cervix",
                icon = Icons.Outlined.Adjust,
                key = LogSectionKey.CERVIX,
                onInfoClick = { activeArticleId = "cervix" },
            ) { style ->
                SubLabel("Opening")
                ExpressiveChoiceChips(CervixOpening.entries, { it == uiState.cervixOpening }, style, viewModel::toggleCervixOpening)
                SubLabel("Firmness")
                ExpressiveChoiceChips(CervixFirmness.entries, { it == uiState.cervixFirmness }, style, viewModel::toggleCervixFirmness)
                SubLabel("Position")
                ExpressiveChoiceChips(CervixPosition.entries, { it == uiState.cervixPosition }, style, viewModel::toggleCervixPosition)
            }

            if (uiState.showPregnancySymptoms) {
                LogSection(
                    title = "Pregnancy",
                    icon = Icons.Outlined.PregnantWoman,
                    key = LogSectionKey.PREGNANCY,
                    onInfoClick = { activeArticleId = "pregnancy-symptoms" },
                ) { style ->
                    ExpressiveChoiceChips(
                        PregnancySymptom.entries,
                        { it in uiState.pregnancySymptoms },
                        style,
                        viewModel::togglePregnancySymptom,
                    )
                    uiState.sleepMinutes?.let {
                        SubLabel("Last sleep from Health Connect: ${it / 60} h ${it % 60} min")
                    }
                    SubLabel("Nausea, headache and backache are under Pain. Swelling is under Symptoms, and tiredness under Mood.")
                }
            }

            if (DayLogSection.MOOD in uiState.shownSections) {
                LogSection(
                    title = "Mood",
                    icon = Icons.Outlined.Mood,
                    key = LogSectionKey.MOOD,
                    onInfoClick = { activeArticleId = "mood" },
                ) { style ->
                    ExpressiveChoiceChips(Mood.entries, { it in uiState.moods }, style, viewModel::toggleMood)
                }
            }

            if (DayLogSection.PAIN in uiState.shownSections) {
                LogSection(
                    title = "Pain",
                    icon = Icons.Outlined.Healing,
                    key = LogSectionKey.PAIN,
                    onInfoClick = { activeArticleId = "pain" },
                ) { style ->
                    ExpressiveChoiceChips(PainType.entries, { it in uiState.pain }, style, viewModel::togglePain)
                }
            }

            if (DayLogSection.SYMPTOMS in uiState.shownSections) {
                LogSection(
                    title = "Symptoms",
                    icon = Icons.Outlined.MonitorHeart,
                    key = LogSectionKey.SYMPTOMS,
                    onInfoClick = { activeArticleId = "symptoms" },
                ) { style ->
                    ExpressiveChoiceChips(Symptom.entries, { it in uiState.symptoms }, style, viewModel::toggleSymptom)
                }
            }

            if (DayLogSection.MEDICATION in uiState.shownSections) {
                LogSection(
                    title = "Medication",
                    icon = Icons.Outlined.MedicationIcon,
                    key = LogSectionKey.MEDICATION,
                    onInfoClick = { activeArticleId = "medication" },
                ) { style ->
                    ExpressiveChoiceChips(Medication.entries, { it in uiState.medication }, style, viewModel::toggleMedication)
                }
            }

            if (DayLogSection.DESIRE in uiState.shownSections) {
                LogSection(
                    title = "Desire",
                    icon = Icons.Outlined.FavoriteBorder,
                    key = LogSectionKey.DESIRE,
                    onInfoClick = { activeArticleId = "desire" },
                ) { style ->
                    ExpressiveChoiceChips(DesireLevel.entries, { it == uiState.desire }, style, viewModel::toggleDesire)
                }
            }

            if (DayLogSection.SEX in uiState.shownSections) {
                LogSection(
                    title = "Sex",
                    icon = Icons.Outlined.People,
                    key = LogSectionKey.SEX,
                    onInfoClick = { activeArticleId = "sex" },
                ) { style ->
                    ExpressiveChoiceChips(SexActivity.entries, { it == uiState.sex }, style, viewModel::toggleSex)
                }
            }

            if (DayLogSection.TESTS in uiState.shownSections) {
                LogSection(
                    title = "Tests",
                    icon = Icons.Outlined.Science,
                    key = LogSectionKey.TESTS,
                    onInfoClick = { activeArticleId = "tests" },
                ) { style ->
                    SubLabel("Ovulation test (LH)")
                    ExpressiveChoiceChips(TestResult.entries, { it == uiState.ovulationTest }, style, viewModel::toggleOvulationTest)
                    SubLabel("Pregnancy test")
                    ExpressiveChoiceChips(TestResult.entries, { it == uiState.pregnancyTest }, style, viewModel::togglePregnancyTest)
                }
            }

            if (DayLogSection.EXERCISE in uiState.shownSections) {
                LogSection(
                    title = "Exercise",
                    icon = Icons.Outlined.FitnessCenter,
                    key = LogSectionKey.EXERCISE,
                    onInfoClick = { activeArticleId = "exercise" },
                ) { style ->
                    ExpressiveChoiceChips(Exercise.entries, { it in uiState.exercise }, style, viewModel::toggleExercise)
                }
            }

            if (DayLogSection.TAGS in uiState.shownSections) {
                LogSection(
                    title = "Tags",
                    icon = Icons.Outlined.Sell,
                    key = LogSectionKey.TAGS,
                    onInfoClick = { activeArticleId = "tags" },
                ) { style ->
                    TagEditor(
                        choices = uiState.tagChoices,
                        selected = uiState.tags,
                        draft = uiState.tagDraft,
                        style = style,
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
                    key = LogSectionKey.NOTE,
                    onInfoClick = { activeArticleId = "note" },
                ) {
                    OutlinedTextField(
                        value = uiState.note,
                        onValueChange = viewModel::setNote,
                        placeholder = { Text("Anything else about today") },
                        minLines = 3,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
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

        StickySaveBar(
            onSave = viewModel::save,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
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
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(horizontal = 4.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        cycleDayNumber?.let {
            Surface(
                shape = RoundedCornerShape(percent = 50),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Text(
                    text = "Cycle day $it",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun LogSection(
    title: String,
    icon: ImageVector,
    key: LogSectionKey,
    onInfoClick: () -> Unit,
    content: @Composable ColumnScope.(LogSectionStyle) -> Unit,
) {
    val style = rememberSectionStyle(key)
    ExpressiveLogSection(
        title = title,
        icon = icon,
        style = style,
        onInfoClick = onInfoClick,
        content = content,
    )
}

@Composable
private fun SubLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** EGG_WHITE -> "Egg white". */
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
    style: LogSectionStyle,
    onDraftChange: (String) -> Unit,
    onToggle: (String) -> Unit,
    onAdd: () -> Unit,
) {
    if (choices.isNotEmpty()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            choices.forEach { tag ->
                ExpressivePillChip(
                    label = tag,
                    selected = tag in selected,
                    style = style,
                    onClick = { onToggle(tag) },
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
        shape = RoundedCornerShape(18.dp),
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
