package com.solene.app.ui.log

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.domain.model.BleedingIntensity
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
import com.solene.app.text.resText
import com.solene.app.domain.model.TestResult
import com.solene.app.ui.components.ArticleBottomSheet
import com.solene.app.ui.components.LocalClock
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
    // Read again on every return, because a log left open overnight is no longer today's.
    val clock = LocalClock.current
    var today by remember { mutableStateOf(LocalDate.now(clock)) }
    LifecycleResumeEffect(Unit) {
        today = LocalDate.now(clock)
        onPauseOrDispose {}
    }

    LaunchedEffect(uiState.isDone) {
        if (uiState.isDone) onDone()
    }

    BackHandler(enabled = unsaved) { confirmDiscard = true }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.log_discard_title)) },
            text = { Text(stringResource(R.string.log_discard_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    viewModel.discard()
                }) { Text(stringResource(R.string.log_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.log_keep_editing)) }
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
            title = { Text(stringResource(R.string.log_clear_title)) },
            text = { Text(stringResource(R.string.log_clear_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clear()
                }) { Text(stringResource(R.string.log_clear)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.log_cancel)) }
            },
        )
    }

    // Save sits in its own bar under the list, so it never covers a chip or the note. Above the keyboard too:
    // the screen is already padded for the system bars, so only the part of the keyboard above them counts.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.systemBars)),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DateHeader(
                date = uiState.date,
                isToday = uiState.date == today,
                cycleDayNumber = uiState.cycleDayNumber,
            )

            LogSection(
                title = stringResource(R.string.log_bleeding),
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
                    SubLabel(stringResource(R.string.log_products))
                    ExpressiveChoiceChips(
                        options = PeriodProduct.entries,
                        isSelected = { it in uiState.periodProducts },
                        style = style,
                        onToggle = viewModel::togglePeriodProduct,
                    )
                }
                if (uiState.bleeding != null) {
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
                            Text(stringResource(R.string.log_exclude_bleeding), style = MaterialTheme.typography.bodyLarge)
                            SubLabel(stringResource(R.string.log_exclude_bleeding_sub))
                        }
                        Switch(
                            checked = uiState.bleedingExcluded,
                            onCheckedChange = null,
                        )
                    }
                }
            }

            LogSection(
                title = stringResource(R.string.log_temperature),
                icon = Icons.Outlined.Thermostat,
                key = LogSectionKey.TEMPERATURE,
                onInfoClick = { activeArticleId = "temperature" },
            ) {
                OutlinedTextField(
                    value = uiState.temperature,
                    onValueChange = viewModel::setTemperature,
                    label = { Text(stringResource(R.string.log_bbt)) },
                    suffix = { Text(uiState.temperatureUnit.symbol) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    isError = uiState.temperatureError != null,
                    supportingText = {
                        Text(uiState.temperatureError?.let { resText(it) } ?: stringResource(R.string.log_bbt_hint))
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
                            text = stringResource(R.string.log_prefilled),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = viewModel::clearTemperaturePrefill) {
                            Text(stringResource(R.string.log_clear))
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
                        Text(stringResource(R.string.log_exclude_temp), style = MaterialTheme.typography.bodyLarge)
                        SubLabel(stringResource(R.string.log_exclude_temp_sub))
                    }
                    Switch(
                        checked = uiState.temperatureExcluded,
                        onCheckedChange = null,
                    )
                }
            }

            LogSection(
                title = stringResource(R.string.log_mucus),
                icon = Icons.Outlined.Opacity,
                key = LogSectionKey.MUCUS,
                onInfoClick = { activeArticleId = "mucus" },
            ) { style ->
                SubLabel(stringResource(R.string.log_mucus_help))
                ExpressiveChoiceChips(MucusQuality.entries, { it == uiState.mucus }, style, viewModel::toggleMucus)
            }

            LogSection(
                title = stringResource(R.string.log_cervix),
                icon = Icons.Outlined.Adjust,
                key = LogSectionKey.CERVIX,
                onInfoClick = { activeArticleId = "cervix" },
            ) { style ->
                SubLabel(stringResource(R.string.log_opening))
                ExpressiveChoiceChips(CervixOpening.entries, { it == uiState.cervixOpening }, style, viewModel::toggleCervixOpening)
                SubLabel(stringResource(R.string.log_firmness))
                ExpressiveChoiceChips(CervixFirmness.entries, { it == uiState.cervixFirmness }, style, viewModel::toggleCervixFirmness)
                SubLabel(stringResource(R.string.log_position))
                ExpressiveChoiceChips(CervixPosition.entries, { it == uiState.cervixPosition }, style, viewModel::toggleCervixPosition)
            }

            if (uiState.showPregnancySymptoms) {
                LogSection(
                    title = stringResource(R.string.log_pregnancy),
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
                    uiState.sleepMinutes?.takeIf { uiState.date == today }?.let {
                        SubLabel(stringResource(R.string.log_last_sleep, it / 60, it % 60))
                    }
                    SubLabel(stringResource(R.string.log_pregnancy_hint))
                }
            }

            if (DayLogSection.MOOD in uiState.shownSections) {
                LogSection(
                    title = stringResource(R.string.log_mood),
                    icon = Icons.Outlined.Mood,
                    key = LogSectionKey.MOOD,
                    onInfoClick = { activeArticleId = "mood" },
                ) { style ->
                    ExpressiveChoiceChips(Mood.entries, { it in uiState.moods }, style, viewModel::toggleMood)
                }
            }

            if (DayLogSection.PAIN in uiState.shownSections) {
                LogSection(
                    title = stringResource(R.string.log_pain),
                    icon = Icons.Outlined.Healing,
                    key = LogSectionKey.PAIN,
                    onInfoClick = { activeArticleId = "pain" },
                ) { style ->
                    ExpressiveChoiceChips(PainType.entries, { it in uiState.pain }, style, viewModel::togglePain)
                }
            }

            if (DayLogSection.SYMPTOMS in uiState.shownSections) {
                LogSection(
                    title = stringResource(R.string.log_symptoms),
                    icon = Icons.Outlined.MonitorHeart,
                    key = LogSectionKey.SYMPTOMS,
                    onInfoClick = { activeArticleId = "symptoms" },
                ) { style ->
                    ExpressiveChoiceChips(Symptom.entries, { it in uiState.symptoms }, style, viewModel::toggleSymptom)
                }
            }

            if (DayLogSection.MEDICATION in uiState.shownSections) {
                LogSection(
                    title = stringResource(R.string.log_medication),
                    icon = Icons.Outlined.MedicationIcon,
                    key = LogSectionKey.MEDICATION,
                    onInfoClick = { activeArticleId = "medication" },
                ) { style ->
                    ExpressiveChoiceChips(Medication.entries, { it in uiState.medication }, style, viewModel::toggleMedication)
                }
            }

            if (DayLogSection.DESIRE in uiState.shownSections) {
                LogSection(
                    title = stringResource(R.string.log_desire),
                    icon = Icons.Outlined.FavoriteBorder,
                    key = LogSectionKey.DESIRE,
                    onInfoClick = { activeArticleId = "desire" },
                ) { style ->
                    ExpressiveChoiceChips(DesireLevel.entries, { it == uiState.desire }, style, viewModel::toggleDesire)
                }
            }

            if (DayLogSection.SEX in uiState.shownSections) {
                LogSection(
                    title = stringResource(R.string.log_sex),
                    icon = Icons.Outlined.People,
                    key = LogSectionKey.SEX,
                    onInfoClick = { activeArticleId = "sex" },
                ) { style ->
                    ExpressiveChoiceChips(SexActivity.entries, { it == uiState.sex }, style, viewModel::toggleSex)
                }
            }

            if (DayLogSection.TESTS in uiState.shownSections) {
                LogSection(
                    title = stringResource(R.string.log_tests),
                    icon = Icons.Outlined.Science,
                    key = LogSectionKey.TESTS,
                    onInfoClick = { activeArticleId = "tests" },
                ) { style ->
                    SubLabel(stringResource(R.string.log_ovulation_test))
                    ExpressiveChoiceChips(TestResult.entries, { it == uiState.ovulationTest }, style, viewModel::toggleOvulationTest)
                    SubLabel(stringResource(R.string.log_pregnancy_test))
                    ExpressiveChoiceChips(TestResult.entries, { it == uiState.pregnancyTest }, style, viewModel::togglePregnancyTest)
                }
            }

            if (DayLogSection.EXERCISE in uiState.shownSections) {
                LogSection(
                    title = stringResource(R.string.log_exercise),
                    icon = Icons.Outlined.FitnessCenter,
                    key = LogSectionKey.EXERCISE,
                    onInfoClick = { activeArticleId = "exercise" },
                ) { style ->
                    ExpressiveChoiceChips(Exercise.entries, { it in uiState.exercise }, style, viewModel::toggleExercise)
                }
            }

            if (DayLogSection.TAGS in uiState.shownSections) {
                LogSection(
                    title = stringResource(R.string.log_tags),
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
                    title = stringResource(R.string.log_note),
                    icon = Icons.Outlined.EditNote,
                    key = LogSectionKey.NOTE,
                    onInfoClick = { activeArticleId = "note" },
                ) {
                    OutlinedTextField(
                        value = uiState.note,
                        onValueChange = viewModel::setNote,
                        placeholder = { Text(stringResource(R.string.log_note_placeholder)) },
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
                    Text(stringResource(R.string.log_clear_day), color = MaterialTheme.colorScheme.error)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }

        StickySaveBar(onSave = viewModel::save)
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
        stringResource(R.string.log_today)
    } else {
        date.format(DateTimeFormatter.ofPattern(stringResource(R.string.log_date_pattern), Locale.getDefault()))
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
                    text = stringResource(R.string.log_cycle_day, it),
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

@androidx.annotation.StringRes
internal fun Enum<*>.labelRes(): Int = when (this) {
    BleedingIntensity.SPOTTING -> R.string.log_bleeding_spotting
    BleedingIntensity.LIGHT -> R.string.log_bleeding_light
    BleedingIntensity.MEDIUM -> R.string.log_bleeding_medium
    BleedingIntensity.HEAVY -> R.string.log_bleeding_heavy
    PeriodProduct.PAD -> R.string.log_product_pad
    PeriodProduct.TAMPON -> R.string.log_product_tampon
    PeriodProduct.CUP -> R.string.log_product_cup
    PeriodProduct.DISC -> R.string.log_product_disc
    PeriodProduct.PERIOD_UNDERWEAR -> R.string.log_product_period_underwear
    PeriodProduct.LINER -> R.string.log_product_liner
    MucusQuality.DRY -> R.string.log_mucus_dry
    MucusQuality.NOTHING -> R.string.log_mucus_nothing
    MucusQuality.MOIST -> R.string.log_mucus_moist
    MucusQuality.STICKY -> R.string.log_mucus_sticky
    MucusQuality.CREAMY -> R.string.log_mucus_creamy
    MucusQuality.EGG_WHITE -> R.string.log_mucus_egg_white
    CervixOpening.CLOSED -> R.string.log_cervix_opening_closed
    CervixOpening.MEDIUM -> R.string.log_cervix_opening_medium
    CervixOpening.OPEN -> R.string.log_cervix_opening_open
    CervixFirmness.FIRM -> R.string.log_cervix_firmness_firm
    CervixFirmness.MEDIUM -> R.string.log_cervix_firmness_medium
    CervixFirmness.SOFT -> R.string.log_cervix_firmness_soft
    CervixPosition.LOW -> R.string.log_cervix_position_low
    CervixPosition.MEDIUM -> R.string.log_cervix_position_medium
    CervixPosition.HIGH -> R.string.log_cervix_position_high
    Mood.HAPPY -> R.string.log_mood_happy
    Mood.SAD -> R.string.log_mood_sad
    Mood.ANXIOUS -> R.string.log_mood_anxious
    Mood.ENERGETIC -> R.string.log_mood_energetic
    Mood.TIRED -> R.string.log_mood_tired
    Mood.CALM -> R.string.log_mood_calm
    Mood.IRRITABLE -> R.string.log_mood_irritable
    Mood.UNMOTIVATED -> R.string.log_mood_unmotivated
    PainType.CRAMPS -> R.string.log_pain_cramps
    PainType.HEADACHE -> R.string.log_pain_headache
    PainType.BACKACHE -> R.string.log_pain_backache
    PainType.BREAST_TENDERNESS -> R.string.log_pain_breast_tenderness
    PainType.BLOATING -> R.string.log_pain_bloating
    PainType.NAUSEA -> R.string.log_pain_nausea
    Symptom.ACNE -> R.string.log_symptom_acne
    Symptom.CRAVINGS -> R.string.log_symptom_cravings
    Symptom.CONSTIPATION -> R.string.log_symptom_constipation
    Symptom.DIARRHEA -> R.string.log_symptom_diarrhea
    Symptom.DIZZINESS -> R.string.log_symptom_dizziness
    Symptom.INSOMNIA -> R.string.log_symptom_insomnia
    Symptom.UNUSUAL_DISCHARGE -> R.string.log_symptom_unusual_discharge
    Symptom.HOT_FLASHES -> R.string.log_symptom_hot_flashes
    Symptom.NIGHT_SWEATS -> R.string.log_symptom_night_sweats
    Symptom.SWELLING -> R.string.log_symptom_swelling
    Symptom.VAGINAL_DRYNESS -> R.string.log_symptom_vaginal_dryness
    Symptom.BRAIN_FOG -> R.string.log_symptom_brain_fog
    Symptom.JOINT_PAIN -> R.string.log_symptom_joint_pain
    Symptom.HEART_PALPITATIONS -> R.string.log_symptom_heart_palpitations
    PregnancySymptom.HEARTBURN -> R.string.log_pregnancy_symptom_heartburn
    PregnancySymptom.POOR_SLEEP -> R.string.log_pregnancy_symptom_poor_sleep
    PregnancySymptom.FETAL_MOVEMENT -> R.string.log_pregnancy_symptom_fetal_movement
    Medication.PAIN_RELIEF -> R.string.log_medication_pain_relief
    Medication.COLD_AND_FLU -> R.string.log_medication_cold_and_flu
    Medication.ANTIHISTAMINE -> R.string.log_medication_antihistamine
    Medication.ANTIBIOTICS -> R.string.log_medication_antibiotics
    Medication.EMERGENCY_CONTRACEPTION -> R.string.log_medication_emergency_contraception
    Exercise.WALKING -> R.string.log_exercise_walking
    Exercise.RUNNING -> R.string.log_exercise_running
    Exercise.CYCLING -> R.string.log_exercise_cycling
    Exercise.SWIMMING -> R.string.log_exercise_swimming
    Exercise.YOGA -> R.string.log_exercise_yoga
    Exercise.STRENGTH -> R.string.log_exercise_strength
    Exercise.DANCE -> R.string.log_exercise_dance
    DesireLevel.LOW -> R.string.log_desire_low
    DesireLevel.MEDIUM -> R.string.log_desire_medium
    DesireLevel.HIGH -> R.string.log_desire_high
    SexActivity.PROTECTED -> R.string.log_sex_protected
    SexActivity.UNPROTECTED -> R.string.log_sex_unprotected
    TestResult.POSITIVE -> R.string.log_test_positive
    TestResult.NEGATIVE -> R.string.log_test_negative
    TestResult.UNCLEAR -> R.string.log_test_unclear
    else -> error("No label for $this")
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
        label = { Text(stringResource(R.string.log_add_tag)) },
        placeholder = { Text(stringResource(R.string.log_add_tag_hint)) },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onAdd() }),
        trailingIcon = {
            IconButton(onClick = onAdd, enabled = draft.isNotBlank()) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.log_add_tag))
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
