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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.pregnancy.BodyParams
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

            ValidationBanner(state.dateError.takeIf { state.step == PregnancyStartStep.DATES })

            val isLast = state.step == PregnancyStartStep.DONE
            BottomActions(
                showBack = state.page > 0,
                primaryLabel = when {
                    isLast -> "Start pregnancy mode"
                    state.page == 0 -> "Get started"
                    else -> "Next"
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
            title = "Let's set Solene up for your pregnancy",
            subtitle = "Pregnancy mode counts your weeks instead of your cycle and adds a few tools for the months ahead. " +
                "It takes about a minute.",
        )
        GroupRow(
            shape = HeroShape,
            icon = Icons.Outlined.History,
            title = "You can leave and come back anytime",
            subtitle = "Nothing changes until you tap Start on the last page.",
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
            title = if (state.useDueDate) "When is your due date?" else "When did your last period start?",
            subtitle = "Solene counts your weeks from the first day of your last period, like most midwives and doctors do.",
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
                        if (state.useDueDate) "Due date" else "First day of last period",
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
                title = "I know my due date instead",
                subtitle = "Use the date from your scan or midwife",
                badgeShape = MaterialShapes.Cookie6Sided.toShape(),
                trailing = {
                    SettingsSwitch(
                        checked = state.useDueDate,
                        onCheckedChange = onUseDueDate,
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .semantics { contentDescription = "I know my due date instead" },
                    )
                },
            )
            GroupRow(
                shape = groupShape(1, 2),
                icon = Icons.Outlined.ChildCare,
                title = state.age?.format() ?: "Not started yet",
                subtitle = if (state.useDueDate) {
                    "Counted from ${state.lastPeriod.format(DateFormat)}"
                } else {
                    "Estimated due date: ${state.dueDate.format(DateFormat)}"
                },
                badgeShape = MaterialShapes.Heart.toShape(),
                badgeContainer = MaterialTheme.colorScheme.tertiaryContainer,
                badgeTint = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }

        Text(
            text = "Due dates are estimates based on 40 weeks from the last period, not medical advice.",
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
        Triple(Icons.Outlined.EventBusy, "Cycle predictions pause", "No period or fertile window estimates while you're pregnant"),
        Triple(Icons.Outlined.NotificationsPaused, "Period and pill reminders pause", "They come back when pregnancy mode ends"),
        Triple(Icons.Outlined.Home, "Home becomes your pregnancy home", "Your week, due date and tools in one place"),
        Triple(Icons.Outlined.EditNote, "The day log adds a few things", "Heartburn, poor sleep and baby movement"),
        Triple(Icons.Outlined.CalendarViewWeek, "The calendar shows week labels", "So you can see which week each day falls in"),
        Triple(Icons.Outlined.History, "Nothing is deleted", "Your cycle history stays exactly as it is"),
    )
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.Autorenew,
            shape = MaterialShapes.Sunny.toShape(),
            title = "What changes",
            subtitle = "Here's what's different in pregnancy mode.",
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
            title = "A few tools for later",
            subtitle = "They live on Home. Use them when they're useful, or not at all.",
            container = MaterialTheme.colorScheme.secondaryContainer,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            GroupRow(
                shape = groupShape(0, 3),
                icon = Icons.Outlined.TouchApp,
                title = "Kick counter",
                subtitle = "Count your baby's movements. Most useful from about week 28.",
                badgeShape = MaterialShapes.Cookie9Sided.toShape(),
            )
            GroupRow(
                shape = groupShape(1, 3),
                icon = Icons.Outlined.Timer,
                title = "Contraction timer",
                subtitle = "Times each contraction and the gap between them.",
                badgeShape = MaterialShapes.Cookie6Sided.toShape(),
            )
            GroupRow(
                shape = groupShape(2, 3),
                icon = Icons.Outlined.ChildCare,
                title = "Your bump",
                subtitle = "A dot figure that grows week by week. This is week $week.",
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
            title = "Share your pregnancy week with your partner?",
            subtitle = "Only if you want to. You can change it anytime in Partner sharing.",
            container = MaterialTheme.colorScheme.tertiaryContainer,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
        )
        GroupRow(
            shape = HeroShape,
            icon = Icons.Outlined.PeopleAlt,
            title = "Share with $partnerLabel",
            subtitle = "They see which week you're in, nothing else from pregnancy mode",
            badgeShape = MaterialShapes.Flower.toShape(),
            trailing = {
                SettingsSwitch(
                    checked = share,
                    onCheckedChange = onShareChange,
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .semantics { contentDescription = "Share your pregnancy week with $partnerLabel" },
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
            title = "Ready when you are",
            subtitle = "You can end pregnancy mode anytime from the bottom of Home.",
        )
        GroupRow(
            shape = HeroShape,
            icon = Icons.Outlined.ChildCare,
            title = state.age?.format() ?: "Not started yet",
            subtitle = "Estimated due date: ${state.dueDate.format(DateFormat)}",
            badgeShape = MaterialShapes.Heart.toShape(),
        )
    }
}
