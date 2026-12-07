package com.solene.app.ui.onboarding

import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.partner.PartnerRole
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * First-startup onboarding — granular, no stock cycle data.
 *
 * 0 Welcome
 * 1 Last period start date (required, no default offset)
 * 2 Day-by-day bleeding intensity for that period
 * 3 Cycle length + optional prior lengths (user-entered only)
 * 4 Optional ovulation day and luteal length
 *
 * Styled in Material 3 Expressive: expressive motion and shapes are scoped to
 * this flow, so the rest of the app keeps its current theme.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(
    onComplete: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.isCompleted) {
        if (uiState.isCompleted) onComplete()
    }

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
            StepProgress(page = uiState.currentPage, total = uiState.totalPages)

            Spacer(modifier = Modifier.height(24.dp))

            val motion = MaterialTheme.motionScheme
            val slideSpring = spring<IntOffset>(
                dampingRatio = 0.6f,
                stiffness = Spring.StiffnessMediumLow,
            )
            AnimatedContent(
                targetState = uiState.currentPage,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(slideSpring) { dir * it / 2 } +
                        fadeIn(motion.defaultEffectsSpec())) togetherWith
                        (slideOutHorizontally(slideSpring) { -dir * it / 2 } +
                            fadeOut(motion.fastEffectsSpec()))
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "onboarding_pages",
            ) { page ->
                when (page) {
                    0 -> WelcomePage(role = uiState.role, onRoleChange = viewModel::setRole)
                    1 -> PeriodDatePage(
                        selectedDate = uiState.lastPeriodDate,
                        today = uiState.today,
                        showDatePicker = uiState.showDatePicker,
                        onToggleDatePicker = { viewModel.toggleDatePicker() },
                        onDateSelected = { viewModel.setLastPeriodDate(it) },
                    )
                    2 -> PeriodIntensityPage(
                        scores = uiState.periodDayScores,
                        onScoreChange = { day, score -> viewModel.setPeriodDayScore(day, score) },
                    )
                    3 -> CycleInfoPage(
                        cycleLength = uiState.averageCycleLength,
                        priorCycleLengthsText = uiState.priorCycleLengthsText,
                        onCycleLengthChange = { viewModel.setCycleLength(it) },
                        onPriorLengthsChange = { viewModel.setPriorCycleLengthsText(it) },
                    )
                    4 -> OvulationTimingPage(
                        ovulationDay = uiState.typicalOvulationDay,
                        lutealLength = uiState.typicalLutealLength,
                        onOvulationChange = { viewModel.setTypicalOvulationDay(it) },
                        onLutealChange = { viewModel.setTypicalLutealLength(it) },
                    )
                }
            }

            ValidationBanner(uiState.validationMessage)

            BottomActions(
                page = uiState.currentPage,
                isLast = uiState.currentPage == uiState.totalPages - 1,
                onBack = { viewModel.previousPage() },
                onNext = { viewModel.nextPage() },
                onSkip = { viewModel.skipAndComplete() },
                onDone = { viewModel.completeOnboarding() },
            )
        }
    }
}

private val OnboardingShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val HeroShape = RoundedCornerShape(32.dp)
private val GroupOuter = 28.dp
private val GroupInner = 6.dp

/** Big outer and small inner corners, so stacked rows read as one surface. */
private fun groupShape(index: Int, count: Int): Shape {
    val top = if (index == 0) GroupOuter else GroupInner
    val bottom = if (index == count - 1) GroupOuter else GroupInner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

// ─── Chrome ─────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StepProgress(page: Int, total: Int) {
    val activeShapes = remember {
        listOf(
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Cookie4Sided,
            MaterialShapes.Sunny,
            MaterialShapes.Cookie6Sided,
            MaterialShapes.Clover4Leaf,
        )
    }
    val dotSpring = spring<Float>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)
    val sizeSpring = spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Step ${page + 1} of $total",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            if (page == total - 1) {
                Text(
                    text = "Optional",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(percent = 50))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (index in 0 until total) {
                val active = index == page
                val completed = index < page
                val targetShape = activeShapes[index % activeShapes.size]
                val morph = remember(targetShape) { Morph(MaterialShapes.Circle, targetShape) }
                val progress by animateFloatAsState(
                    targetValue = if (active) 1f else 0f,
                    animationSpec = dotSpring,
                    label = "step_dot_morph_$index",
                )
                val dotSize by animateDpAsState(
                    targetValue = when {
                        active -> 24.dp
                        completed -> 12.dp
                        else -> 10.dp
                    },
                    animationSpec = sizeSpring,
                    label = "step_dot_size_$index",
                )
                val dotColor by animateColorAsState(
                    targetValue = when {
                        active -> MaterialTheme.colorScheme.primary
                        completed -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    label = "step_dot_color_$index",
                )
                Box(
                    modifier = Modifier
                        .size(dotSize)
                        .drawBehind {
                            val path = morph.toPath(progress)
                            path.transform(Matrix().apply { scale(size.width, size.height) })
                            drawPath(path, dotColor)
                        },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ValidationBanner(message: String?) {
    // Keep the last text so the banner doesn't go blank while it animates out.
    var shown by remember { mutableStateOf("") }
    if (message != null) shown = message

    AnimatedVisibility(
        visible = message != null,
        enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
            fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
        exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) +
            fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Outlined.ErrorOutline, contentDescription = null)
                Text(shown, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BottomActions(
    page: Int,
    isLast: Boolean,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onDone: () -> Unit,
) {
    val height = ButtonDefaults.MediumContainerHeight
    val padding = ButtonDefaults.contentPaddingFor(height)
    val textStyle = ButtonDefaults.textStyleFor(height)
    val iconSize = ButtonDefaults.iconSizeFor(height)

    // Flows the main button onto its own line at big font sizes instead of squeezing its label.
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (page > 0) {
            OutlinedIconButton(
                onClick = onBack,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(height),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        if (isLast && page > 0) {
            TextButton(
                onClick = onSkip,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.heightIn(min = height),
                contentPadding = padding,
            ) { Text("Skip", style = textStyle) }
        }
        Button(
            onClick = if (isLast) onDone else onNext,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.heightIn(min = height),
            contentPadding = padding,
        ) {
            Text(
                text = when {
                    isLast -> "Done"
                    page == 0 -> "Get started"
                    else -> "Next"
                },
                style = textStyle,
            )
            Spacer(modifier = Modifier.width(ButtonDefaults.iconSpacingFor(height)))
            Icon(
                imageVector = if (isLast) Icons.Filled.Check else Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

// ─── Shared page parts ──────────────────────────────────────────────

/** Tonal badge clipped to one of the expressive shapes. */
@Composable
private fun ShapeBadge(
    icon: ImageVector,
    shape: Shape,
    size: Int = 64,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    tint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(shape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size((size * 0.45f).dp))
    }
}

@Composable
private fun PageHeader(
    icon: ImageVector,
    shape: Shape,
    title: String,
    subtitle: String,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    tint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    val pop = remember { Animatable(0.75f) }
    LaunchedEffect(Unit) {
        pop.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow))
    }
    Box(
        modifier = Modifier.graphicsLayer {
            scaleX = pop.value
            scaleY = pop.value
        },
    ) {
        ShapeBadge(
            icon = icon,
            shape = shape,
            size = 96,
            container = container,
            tint = tint,
        )
    }
    Spacer(modifier = Modifier.height(20.dp))
    Text(
        text = title,
        style = MaterialTheme.typography.displaySmall,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading() },
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(24.dp))
}

@Composable
private fun PageColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 8.dp),
        content = content,
    )
}

/** One row of a connected group: tonal surface, optional small badge and title. */
@Composable
private fun GroupRow(
    shape: Shape,
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    badgeShape: Shape = RoundedCornerShape(14.dp),
    badgeContainer: Color = MaterialTheme.colorScheme.primaryContainer,
    badgeTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    trailing: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    ShapeBadge(
                        icon = icon,
                        shape = badgeShape,
                        size = 44,
                        container = badgeContainer,
                        tint = badgeTint,
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                trailing()
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

// ─── Pages ──────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WelcomePage(role: PartnerRole?, onRoleChange: (PartnerRole) -> Unit) {
    val pop = remember { Animatable(0.6f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) { pop.animateTo(1f, spec) }

    // Centred when it fits, scrollable when large text pushes it past the screen.
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier.graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                },
            ) {
                ShapeBadge(Icons.Outlined.Spa, MaterialShapes.Cookie9Sided.toShape(), size = 168)
            }

            Spacer(modifier = Modifier.height(40.dp))

            Text(
                text = "Welcome to Solene",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Solene predicts your cycle on your phone with an XGBoost model trained on NFP cycle data. " +
                    "It only uses what you enter and never fills in made-up cycles.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(28.dp))

            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                RoleOption(
                    shape = groupShape(0, 2),
                    icon = Icons.Outlined.WaterDrop,
                    title = "I track my cycle",
                    subtitle = "Log your periods and see your predictions",
                    selected = role == PartnerRole.TRACKER,
                    onClick = { onRoleChange(PartnerRole.TRACKER) },
                )
                RoleOption(
                    shape = groupShape(1, 2),
                    icon = Icons.Outlined.VolunteerActivism,
                    title = "I'm supporting my partner",
                    subtitle = "See what your partner shares with you from their Solene",
                    selected = role == PartnerRole.PARTNER,
                    onClick = { onRoleChange(PartnerRole.PARTNER) },
                )
            }
            Text(
                text = "You can change this later in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

/** One of the two first-launch choices, filled in when picked. */
@Composable
private fun RoleOption(
    shape: Shape,
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = shape,
        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShapeBadge(
                icon = icon,
                shape = RoundedCornerShape(14.dp),
                size = 44,
                container = if (selected) colors.primary else colors.primaryContainer,
                tint = if (selected) colors.onPrimary else colors.onPrimaryContainer,
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = LocalContentColor.current.copy(alpha = 0.8f))
            }
            if (selected) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(Icons.Filled.Check, contentDescription = null)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PeriodDatePage(
    selectedDate: LocalDate?,
    today: LocalDate,
    showDatePicker: Boolean,
    onToggleDatePicker: () -> Unit,
    onDateSelected: (LocalDate) -> Unit,
) {
    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = (selectedDate ?: today)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = onToggleDatePicker,
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis)
                            .atZone(ZoneId.systemDefault())
                            .toLocalDate()
                        onDateSelected(date)
                    }
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = onToggleDatePicker) { Text("Cancel") }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    PageColumn {
        PageHeader(
            icon = Icons.Outlined.CalendarMonth,
            shape = MaterialShapes.Cookie4Sided.toShape(),
            title = "When did your last period start?",
            subtitle = "There's no default date. Pick the day it actually started.",
            container = MaterialTheme.colorScheme.secondaryContainer,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )

        // Springy press: the card dips a little and bounces back.
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.96f else 1f,
            animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
            label = "date_card_press",
        )
        val picked = selectedDate != null

        Card(
            onClick = onToggleDatePicker,
            interactionSource = interaction,
            shape = HeroShape,
            colors = CardDefaults.cardColors(
                containerColor = if (picked) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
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
                    container = if (picked) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.primaryContainer,
                    tint = if (picked) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("Start date", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = selectedDate?.format(DateTimeFormatter.ofPattern("MMMM d, yyyy"))
                            ?: "Tap to choose a date",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PeriodIntensityPage(
    scores: List<Int>,
    onScoreChange: (dayIndex: Int, score: Int) -> Unit,
) {
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.WaterDrop,
            shape = MaterialShapes.Sunny.toShape(),
            title = "How was each day of that period?",
            subtitle = "The on-device model uses how heavy each day was. Leave days you didn't bleed as None.",
            container = MaterialTheme.colorScheme.errorContainer,
            tint = MaterialTheme.colorScheme.onErrorContainer,
        )

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            scores.forEachIndexed { index, score ->
                val day = index + 1
                GroupRow(
                    shape = groupShape(index, scores.size),
                    title = "Day $day",
                    trailing = {
                        if (score > 0) {
                            Text(
                                text = BleedingScore.entries.first { it.score == score }.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BleedingScore.entries.forEach { option ->
                            ToggleButton(
                                checked = score == option.score,
                                onCheckedChange = { onScoreChange(index, option.score) },
                                colors = ToggleButtonDefaults.toggleButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .semantics {
                                        contentDescription = "Day $day, ${option.label}"
                                    },
                            ) { Text(option.label) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CycleInfoPage(
    cycleLength: Int?,
    priorCycleLengthsText: String,
    onCycleLengthChange: (Int?) -> Unit,
    onPriorLengthsChange: (String) -> Unit,
) {
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.Loop,
            shape = MaterialShapes.Cookie6Sided.toShape(),
            title = "Your cycle length",
            subtitle = "Solene won't fill in a standard 28-day cycle for you. Enter what you know.",
            container = MaterialTheme.colorScheme.tertiaryContainer,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
        )

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            GroupRow(
                shape = groupShape(0, 2),
                icon = Icons.Outlined.Timelapse,
                title = "Usual cycle length",
                subtitle = "Required unless you list prior cycle lengths below",
                badgeShape = MaterialShapes.Cookie6Sided.toShape(),
                badgeContainer = MaterialTheme.colorScheme.tertiaryContainer,
                badgeTint = MaterialTheme.colorScheme.onTertiaryContainer,
            ) {
                OutlinedTextField(
                    value = cycleLength?.toString().orEmpty(),
                    onValueChange = { text ->
                        if (text.isBlank()) onCycleLengthChange(null)
                        else text.toIntOrNull()?.let(onCycleLengthChange)
                    },
                    label = { Text("Usual cycle length (days)") },
                    placeholder = { Text("e.g. 30") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )

                AnimatedVisibility(
                    visible = cycleLength != null,
                    enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                        fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) +
                        fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                ) {
                    // Remember the last value so the slider doesn't jump while it animates out.
                    var last by remember { mutableIntStateOf(cycleLength ?: 28) }
                    if (cycleLength != null) last = cycleLength
                    Column(modifier = Modifier.padding(top = 16.dp)) {
                        Text(
                            text = "$last days",
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Slider(
                            value = last.toFloat(),
                            onValueChange = { onCycleLengthChange(it.toInt()) },
                            valueRange = 18f..60f,
                            steps = 41,
                            modifier = Modifier.semantics { contentDescription = "Usual cycle length" },
                        )
                    }
                }
            }

            GroupRow(
                shape = groupShape(1, 2),
                icon = Icons.Outlined.History,
                title = "Prior cycle lengths",
                subtitle = "Optional",
                badgeShape = MaterialShapes.Cookie4Sided.toShape(),
                badgeContainer = MaterialTheme.colorScheme.tertiaryContainer,
                badgeTint = MaterialTheme.colorScheme.onTertiaryContainer,
            ) {
                OutlinedTextField(
                    value = priorCycleLengthsText,
                    onValueChange = onPriorLengthsChange,
                    label = { Text("Prior completed cycle lengths") },
                    placeholder = { Text("e.g. 27, 29, 28") },
                    supportingText = {
                        Text("Oldest first, and only the ones you actually remember. With 1 or 2, the on-device model fills in the rest. With 3 or more, Solene uses the median of your recent cycles.")
                    },
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OvulationTimingPage(
    ovulationDay: Int?,
    lutealLength: Int?,
    onOvulationChange: (Int?) -> Unit,
    onLutealChange: (Int?) -> Unit,
) {
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.Science,
            shape = MaterialShapes.Clover4Leaf.toShape(),
            title = "Ovulation timing",
            subtitle = "Both are optional. Solene only uses them until you've logged 3 cycles.",
            container = MaterialTheme.colorScheme.secondaryContainer,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            GroupRow(
                shape = groupShape(0, 2),
                icon = Icons.Outlined.Egg,
                title = "Typical ovulation day",
                subtitle = "The cycle day you usually ovulate",
                badgeShape = MaterialShapes.Clover4Leaf.toShape(),
                badgeContainer = MaterialTheme.colorScheme.secondaryContainer,
                badgeTint = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                OutlinedTextField(
                    value = ovulationDay?.toString().orEmpty(),
                    onValueChange = { onOvulationChange(it.toIntOrNull()) },
                    label = { Text("Typical ovulation day (cycle day)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            GroupRow(
                shape = groupShape(1, 2),
                icon = Icons.Outlined.HourglassBottom,
                title = "Typical luteal length",
                subtitle = "Days from ovulation to your next period",
                badgeShape = MaterialShapes.Sunny.toShape(),
                badgeContainer = MaterialTheme.colorScheme.secondaryContainer,
                badgeTint = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                OutlinedTextField(
                    value = lutealLength?.toString().orEmpty(),
                    onValueChange = { onLutealChange(it.toIntOrNull()) },
                    label = { Text("Typical luteal length (days)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
