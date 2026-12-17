package com.solene.app.ui.pregnancy

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarViewWeek
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.NotificationsPaused
import androidx.compose.material.icons.outlined.PeopleAlt
import androidx.compose.material.icons.outlined.PregnantWoman
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.R
import com.solene.app.data.pregnancy.BodyParams
import com.solene.app.text.resText
import com.solene.app.ui.components.SoleneDatePickerDialog
import com.solene.app.ui.onboarding.BottomActions
import com.solene.app.ui.onboarding.GroupRow
import com.solene.app.ui.onboarding.HeroShape
import com.solene.app.ui.onboarding.OnboardingShapes
import com.solene.app.ui.onboarding.PageColumn
import com.solene.app.ui.onboarding.PageHeader
import com.solene.app.ui.onboarding.ShapeBadge
import com.solene.app.ui.onboarding.StepProgress
import com.solene.app.ui.onboarding.ValidationBanner
import com.solene.app.ui.onboarding.groupShape
import com.solene.app.ui.settings.SettingsSwitch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DateFormat = DateTimeFormatter.ofPattern("MMMM d, yyyy")

/** One question per page, in the onboarding style. Back steps back through the pages. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PregnancyStartScreen(
    onDone: () -> Unit,
    viewModel: PregnancyStartViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val state = uiState ?: return

    LaunchedEffect(state.started) {
        if (state.started) onDone()
    }
    BackHandler(enabled = state.page > 0) { viewModel.back() }

    MaterialExpressiveTheme(
        colorScheme = MaterialTheme.colorScheme,
        typography = MaterialTheme.typography,
        shapes = OnboardingShapes,
        motionScheme = MotionScheme.expressive(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            StepProgress(page = state.page, total = state.steps.size, isOptional = state.step == PregnancyStartStep.PARTNER)
            Spacer(modifier = Modifier.height(24.dp))

            val motion = MaterialTheme.motionScheme
            val slideSpring = spring<IntOffset>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)
            AnimatedContent(
                targetState = state.step,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(slideSpring) { dir * it / 2 } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                        (slideOutHorizontally(slideSpring) { -dir * it / 2 } + fadeOut(motion.fastEffectsSpec()))
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "pregnancy_start_pages",
            ) { step ->
                when (step) {
                    PregnancyStartStep.WELCOME -> WelcomePage()
                    PregnancyStartStep.DATES -> DatesPage(
                        state = state,
                        onLastPeriod = viewModel::setLastPeriod,
                        onDueDate = viewModel::setDueDate,
                        onUseDueDate = viewModel::setUseDueDate,
                    )
                    PregnancyStartStep.CHANGES -> ChangesPage()
                    PregnancyStartStep.TOOLS -> ToolsPage(week = state.age?.weeks ?: 0, params = state.bodyParams)
                    PregnancyStartStep.PARTNER -> PartnerPage(
                        partnerLabel = state.partnerLabel,
                        share = state.shareWeek,
                        onShareChange = viewModel::setShareWeek,
                    )
                    PregnancyStartStep.DONE -> DonePage(state)
                }
            }

            val dateError = state.dateError?.let { error ->
                if (error.weeks != null) stringResource(error.res, error.weeks) else stringResource(error.res)
            }
            ValidationBanner(dateError.takeIf { state.step == PregnancyStartStep.DATES })

            val isLast = state.step == PregnancyStartStep.DONE
            BottomActions(
                showBack = state.page > 0,
                primaryLabel = when {
                    isLast -> stringResource(R.string.pregnancy_start_mode)
                    state.page == 0 -> stringResource(R.string.pregnancy_get_started)
                    else -> stringResource(R.string.pregnancy_next)
                },
                primaryIcon = if (isLast) Icons.Filled.Check else Icons.AutoMirrored.Filled.ArrowForward,
                onBack = viewModel::back,
                onPrimary = if (isLast) viewModel::start else viewModel::next,
                primaryEnabled = state.step != PregnancyStartStep.DATES || state.dateError == null,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WelcomePage() {
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.PregnantWoman,
            shape = MaterialShapes.Cookie9Sided.toShape(),
            title = stringResource(R.string.pregnancy_welcome_title),
            subtitle = stringResource(R.string.pregnancy_welcome_subtitle),
        )
        GroupRow(
            shape = HeroShape,
            icon = Icons.Outlined.History,
            title = stringResource(R.string.pregnancy_leave_title),
            subtitle = stringResource(R.string.pregnancy_leave_subtitle),
            badgeShape = MaterialShapes.Cookie6Sided.toShape(),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DatesPage(
    state: PregnancyStartUiState,
    onLastPeriod: (LocalDate) -> Unit,
    onDueDate: (LocalDate) -> Unit,
    onUseDueDate: (Boolean) -> Unit,
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val picked = if (state.useDueDate) state.dueDate else state.lastPeriod
    if (showPicker) {
        SoleneDatePickerDialog(
            initialDate = picked,
            onDateSelected = {
                if (state.useDueDate) onDueDate(it) else onLastPeriod(it)
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }

    PageColumn {
        PageHeader(
            icon = Icons.Outlined.CalendarMonth,
            shape = MaterialShapes.Cookie4Sided.toShape(),
            title = if (state.useDueDate) {
                stringResource(R.string.pregnancy_when_due)
            } else {
                stringResource(R.string.pregnancy_when_period)
            },
            subtitle = stringResource(R.string.pregnancy_dates_subtitle),
            container = MaterialTheme.colorScheme.secondaryContainer,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )

        Card(
            onClick = { showPicker = true },
            shape = HeroShape,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ShapeBadge(
                    icon = Icons.Outlined.EditCalendar,
                    shape = RoundedCornerShape(16.dp),
                    size = 52,
                    container = MaterialTheme.colorScheme.primary,
                    tint = MaterialTheme.colorScheme.onPrimary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (state.useDueDate) {
                            stringResource(R.string.pregnancy_due_date)
                        } else {
                            stringResource(R.string.pregnancy_first_day)
                        },
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(picked.format(DateFormat), style = MaterialTheme.typography.headlineSmall)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            GroupRow(
                shape = groupShape(0, 2),
                icon = Icons.Outlined.Event,
                title = stringResource(R.string.pregnancy_know_due_date),
                subtitle = stringResource(R.string.pregnancy_know_due_date_subtitle),
                badgeShape = MaterialShapes.Cookie6Sided.toShape(),
                trailing = {
                    val dueDateSwitch = stringResource(R.string.pregnancy_know_due_date)
                    SettingsSwitch(
                        checked = state.useDueDate,
                        onCheckedChange = onUseDueDate,
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .semantics { contentDescription = dueDateSwitch },
                    )
                },
            )
            GroupRow(
                shape = groupShape(1, 2),
                icon = Icons.Outlined.ChildCare,
                title = state.age?.format()?.let { resText(it) } ?: stringResource(R.string.pregnancy_not_started),
                subtitle = if (state.useDueDate) {
                    stringResource(R.string.pregnancy_counted_from, state.lastPeriod.format(DateFormat))
                } else {
                    stringResource(R.string.pregnancy_estimated_due, state.dueDate.format(DateFormat))
                },
                badgeShape = MaterialShapes.Heart.toShape(),
                badgeContainer = MaterialTheme.colorScheme.tertiaryContainer,
                badgeTint = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }

        Text(
            text = stringResource(R.string.pregnancy_due_estimate_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChangesPage() {
    val rows = listOf(
        Triple(Icons.Outlined.EventBusy, stringResource(R.string.pregnancy_change_predictions), stringResource(R.string.pregnancy_change_predictions_sub)),
        Triple(Icons.Outlined.NotificationsPaused, stringResource(R.string.pregnancy_change_reminders), stringResource(R.string.pregnancy_change_reminders_sub)),
        Triple(Icons.Outlined.Home, stringResource(R.string.pregnancy_change_home), stringResource(R.string.pregnancy_change_home_sub)),
        Triple(Icons.Outlined.EditNote, stringResource(R.string.pregnancy_change_log), stringResource(R.string.pregnancy_change_log_sub)),
        Triple(Icons.Outlined.CalendarViewWeek, stringResource(R.string.pregnancy_change_calendar), stringResource(R.string.pregnancy_change_calendar_sub)),
        Triple(Icons.Outlined.History, stringResource(R.string.pregnancy_change_history), stringResource(R.string.pregnancy_change_history_sub)),
    )
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.Autorenew,
            shape = MaterialShapes.Sunny.toShape(),
            title = stringResource(R.string.pregnancy_what_changes),
            subtitle = stringResource(R.string.pregnancy_what_changes_sub),
            container = MaterialTheme.colorScheme.tertiaryContainer,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            rows.forEachIndexed { index, (icon, title, subtitle) ->
                GroupRow(
                    shape = groupShape(index, rows.size),
                    icon = icon,
                    title = title,
                    subtitle = subtitle,
                    badgeContainer = MaterialTheme.colorScheme.tertiaryContainer,
                    badgeTint = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ToolsPage(week: Int, params: BodyParams) {
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.Widgets,
            shape = MaterialShapes.Clover4Leaf.toShape(),
            title = stringResource(R.string.pregnancy_tools_later),
            subtitle = stringResource(R.string.pregnancy_tools_later_sub),
            container = MaterialTheme.colorScheme.secondaryContainer,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            GroupRow(
                shape = groupShape(0, 3),
                icon = Icons.Outlined.TouchApp,
                title = stringResource(R.string.pregnancy_kick_counter),
                subtitle = stringResource(R.string.pregnancy_kick_counter_sub),
                badgeShape = MaterialShapes.Cookie9Sided.toShape(),
            )
            GroupRow(
                shape = groupShape(1, 3),
                icon = Icons.Outlined.Timer,
                title = stringResource(R.string.pregnancy_contraction_timer),
                subtitle = stringResource(R.string.pregnancy_contraction_timer_sub),
                badgeShape = MaterialShapes.Cookie6Sided.toShape(),
            )
            GroupRow(
                shape = groupShape(2, 3),
                icon = Icons.Outlined.ChildCare,
                title = stringResource(R.string.pregnancy_your_bump),
                subtitle = stringResource(R.string.pregnancy_your_bump_sub, week),
                badgeShape = MaterialShapes.Heart.toShape(),
            ) {
                BellyDotMatrix(
                    week = week,
                    params = params,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PartnerPage(partnerLabel: String, share: Boolean, onShareChange: (Boolean) -> Unit) {
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.PeopleAlt,
            shape = MaterialShapes.Flower.toShape(),
            title = stringResource(R.string.pregnancy_share_week_title),
            subtitle = stringResource(R.string.pregnancy_share_week_sub),
            container = MaterialTheme.colorScheme.tertiaryContainer,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
        )
        GroupRow(
            shape = HeroShape,
            icon = Icons.Outlined.PeopleAlt,
            title = stringResource(R.string.pregnancy_share_with, partnerLabel),
            subtitle = stringResource(R.string.pregnancy_share_with_sub),
            badgeShape = MaterialShapes.Flower.toShape(),
            trailing = {
                val shareDescription = stringResource(R.string.pregnancy_share_week_switch, partnerLabel)
                SettingsSwitch(
                    checked = share,
                    onCheckedChange = onShareChange,
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .semantics { contentDescription = shareDescription },
                )
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DonePage(state: PregnancyStartUiState) {
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.TaskAlt,
            shape = MaterialShapes.Puffy.toShape(),
            title = stringResource(R.string.pregnancy_ready_title),
            subtitle = stringResource(R.string.pregnancy_ready_sub),
        )
        GroupRow(
            shape = HeroShape,
            icon = Icons.Outlined.ChildCare,
            title = state.age?.format()?.let { resText(it) } ?: stringResource(R.string.pregnancy_not_started),
            subtitle = stringResource(R.string.pregnancy_estimated_due, state.dueDate.format(DateFormat)),
            badgeShape = MaterialShapes.Heart.toShape(),
        )
    }
}
