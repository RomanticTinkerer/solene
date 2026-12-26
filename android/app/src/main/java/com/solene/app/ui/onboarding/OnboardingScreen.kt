package com.solene.app.ui.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.graphics.shapes.Morph
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.R
import com.solene.app.data.datastore.partnerPeriodHeadsUp
import com.solene.app.data.partner.PartnerRole
import com.solene.app.ui.components.SoleneDatePickerDialog
import com.solene.app.ui.lock.AppLockSettingsRows
import com.solene.app.ui.lock.biometricLabel
import com.solene.app.ui.settings.ChoicePills
import com.solene.app.ui.settings.GoalRows
import com.solene.app.ui.settings.IncomingFileDialogs
import com.solene.app.ui.settings.NotificationsOffRow
import com.solene.app.ui.settings.SettingsRow
import com.solene.app.ui.settings.SettingsSection
import com.solene.app.ui.settings.SettingsSwitch
import com.solene.app.ui.settings.SettingsTimePicker
import com.solene.app.ui.settings.SettingsToggleRow
import com.solene.app.ui.settings.SettingsUiState
import com.solene.app.ui.settings.SettingsViewModel
import com.solene.app.ui.settings.TimeChangeRow
import com.solene.app.ui.settings.TimePickerTarget
import com.solene.app.ui.settings.Tone
import com.solene.app.ui.settings.rememberImportPicker
import com.solene.app.ui.settings.rememberReminderPermission
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

/**
 * First-startup setup. Nothing about cycles is made up: what she doesn't know stays empty.
 *
 * Tracker: Welcome, What it's for, Last period start, How long it lasted, Cycle length,
 * Reminders, Privacy, Share with a partner. A period or cycle length already in her logs isn't asked,
 * and "I'm pregnant" skips the period questions and ends in the start of pregnancy mode.
 * Partner: Welcome, Permissions, Privacy, Pair with your partner.
 *
 * Goal, reminders and privacy are the rows from Settings and save at once, like there.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(
    onComplete: (openPartnerAfter: Boolean, startPregnancy: Boolean) -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
    settings: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settingsState by settings.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val bioLabel = remember { biometricLabel(context) }
    val partnerHeadsUp by context.partnerPeriodHeadsUp.collectAsStateWithLifecycle(initialValue = false)
    val remindersOn = if (uiState.role == PartnerRole.PARTNER) partnerHeadsUp else uiState.anyReminderEnabled
    var notificationPermissionGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var notificationPromptDismissed by rememberSaveable { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationPermissionGranted = granted || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
    }
    val showNotificationPrompt = remindersOn &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        !notificationPermissionGranted &&
        !notificationPromptDismissed
    val importFile = rememberImportPicker(settings)
    IncomingFileDialogs(settingsState, settings)

    LaunchedEffect(uiState.isCompleted) {
        if (uiState.isCompleted) onComplete(uiState.openPartnerAfterCompletion, uiState.startPregnancyAfterCompletion)
    }
    BackHandler(enabled = uiState.currentPage > 0) { viewModel.previousPage() }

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
            val currentStep = uiState.currentStep
            StepProgress(
                page = uiState.currentPage,
                total = uiState.totalPages,
                isOptional = currentStep == OnboardingStep.REMINDERS ||
                    currentStep == OnboardingStep.PRIVACY ||
                    currentStep == OnboardingStep.SHARE_WITH_PARTNER ||
                    currentStep == OnboardingStep.PAIR_WITH_PARTNER,
            )

            Spacer(modifier = Modifier.height(24.dp))

            val motion = MaterialTheme.motionScheme
            val slideSpring = spring<IntOffset>(
                dampingRatio = 0.6f,
                stiffness = Spring.StiffnessMediumLow,
            )
            AnimatedContent(
                targetState = currentStep,
                transitionSpec = {
                    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally(slideSpring) { dir * it / 2 } +
                        fadeIn(motion.defaultEffectsSpec())) togetherWith
                        (slideOutHorizontally(slideSpring) { -dir * it / 2 } +
                            fadeOut(motion.fastEffectsSpec()))
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "onboarding_pages",
            ) { step ->
                when (step) {
                    OnboardingStep.WELCOME -> WelcomePage(
                        role = uiState.role,
                        onRoleChange = viewModel::setRole,
                        onHaveBackup = {
                            viewModel.setRole(PartnerRole.TRACKER)
                            importFile()
                        },
                    )
                    OnboardingStep.GOAL -> PageColumn {
                        PageHeader(
                            icon = Icons.Outlined.Flag,
                            shape = MaterialShapes.Cookie9Sided.toShape(),
                            title = stringResource(R.string.onboarding_goal_title),
                            subtitle = stringResource(R.string.onboarding_goal_sub),
                        )
                        SettingsSection(title = null, tone = Tone.Cycle, modifier = Modifier.selectableGroup()) {
                            GoalRows(
                                uiState = settingsState,
                                viewModel = settings,
                                onStartPregnancy = { viewModel.setPregnant(true) },
                                pregnancyPicked = uiState.answers.pregnant,
                                onGoal = { goal ->
                                    settings.setTrackingGoal(goal)
                                    viewModel.setPregnant(false)
                                },
                            )
                        }
                    }
                    OnboardingStep.PERIOD_DATE -> PeriodDatePage(
                        selectedDate = uiState.lastPeriodDate,
                        noDate = uiState.answers.noPeriodDate,
                        today = uiState.today,
                        onDateSelected = viewModel::setLastPeriodDate,
                        onNoDate = { viewModel.setNoPeriodDate(true) },
                    )
                    OnboardingStep.PERIOD_LENGTH -> PeriodLengthPage(uiState, viewModel)
                    OnboardingStep.CYCLE_LENGTH -> CycleLengthPage(uiState, viewModel)
                    OnboardingStep.REMINDERS -> RemindersPage(settingsState, settings, pregnant = uiState.answers.pregnant)
                    OnboardingStep.PERMISSIONS -> PermissionsPage(
                        biometricLabel = bioLabel,
                        showNotificationPrompt = showNotificationPrompt,
                        onAllowNotifications = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onDismissNotificationPrompt = { notificationPromptDismissed = true },
                    )
                    OnboardingStep.PRIVACY -> PrivacyPage(
                        settingsState = settingsState,
                        settings = settings,
                        biometricLabel = bioLabel,
                        showPermissions = uiState.role != PartnerRole.PARTNER,
                    )
                    OnboardingStep.SHARE_WITH_PARTNER -> ShareWithPartnerPage(
                        shareNow = uiState.answers.shareWithPartnerNow,
                        onShareNowChange = viewModel::setShareWithPartnerNow,
                    )
                    OnboardingStep.PAIR_WITH_PARTNER -> PartnerPairPage()
                }
            }

            ValidationBanner(uiState.validationMessage?.let { stringResource(it) })

            val isLast = uiState.currentPage == uiState.totalPages - 1
            val pairing = currentStep == OnboardingStep.PAIR_WITH_PARTNER
            BottomActions(
                showBack = uiState.currentPage > 0,
                primaryLabel = when {
                    pairing -> stringResource(R.string.onboarding_open_pairing)
                    isLast -> stringResource(R.string.onboarding_done)
                    uiState.currentPage == 0 -> stringResource(R.string.onboarding_get_started)
                    else -> stringResource(R.string.onboarding_next)
                },
                primaryIcon = if (isLast && !pairing) Icons.Filled.Check else Icons.AutoMirrored.Filled.ArrowForward,
                onBack = { viewModel.previousPage() },
                onPrimary = { if (isLast) viewModel.completeOnboarding() else viewModel.nextPage() },
                skipLabel = when (currentStep) {
                    OnboardingStep.SHARE_WITH_PARTNER,
                    OnboardingStep.PAIR_WITH_PARTNER,
                    -> stringResource(R.string.onboarding_skip)
                    else -> null
                },
                onSkip = { viewModel.skipCurrentStep() },
            )
        }
    }
}

internal val OnboardingShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

internal val HeroShape = RoundedCornerShape(32.dp)
private val GroupOuter = 28.dp
private val GroupInner = 6.dp

/** Big outer and small inner corners, so stacked rows read as one surface. */
internal fun groupShape(index: Int, count: Int): Shape {
    val top = if (index == 0) GroupOuter else GroupInner
    val bottom = if (index == count - 1) GroupOuter else GroupInner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

// ─── Chrome ─────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StepProgress(page: Int, total: Int, isOptional: Boolean) {
    val activeShapes = remember {
        listOf(
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Cookie4Sided,
            MaterialShapes.Sunny,
            MaterialShapes.Cookie6Sided,
            MaterialShapes.Clover4Leaf,
            MaterialShapes.Puffy,
            MaterialShapes.Pentagon,
            MaterialShapes.Flower,
        )
    }
    val dotSpring = spring<Float>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)
    val sizeSpring = spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.onboarding_step, page + 1, total),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            if (isOptional) {
                Text(
                    text = stringResource(R.string.onboarding_optional),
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
internal fun ValidationBanner(message: String?) {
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
internal fun BottomActions(
    showBack: Boolean,
    primaryLabel: String,
    primaryIcon: ImageVector,
    onBack: () -> Unit,
    onPrimary: () -> Unit,
    skipLabel: String? = null,
    onSkip: () -> Unit = {},
    primaryEnabled: Boolean = true,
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
        if (showBack) {
            OutlinedIconButton(
                onClick = onBack,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(height),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.onboarding_back))
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        if (skipLabel != null) {
            TextButton(
                onClick = onSkip,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.heightIn(min = height),
                contentPadding = padding,
            ) { Text(skipLabel, style = textStyle, textAlign = TextAlign.Center) }
        }
        Button(
            onClick = onPrimary,
            enabled = primaryEnabled,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.heightIn(min = height),
            contentPadding = padding,
        ) {
            Text(
                text = primaryLabel,
                style = textStyle,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.width(ButtonDefaults.iconSpacingFor(height)))
            Icon(
                imageVector = primaryIcon,
                contentDescription = null,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

// ─── Shared page parts ──────────────────────────────────────────────

/** Tonal badge clipped to one of the expressive shapes. */
@Composable
internal fun ShapeBadge(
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
internal fun PageHeader(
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
internal fun PageColumn(content: @Composable ColumnScope.() -> Unit) {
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
internal fun GroupRow(
    shape: Shape,
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    badgeShape: Shape = RoundedCornerShape(14.dp),
    badgeContainer: Color = MaterialTheme.colorScheme.primaryContainer,
    badgeTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    trailing: @Composable () -> Unit = {},
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        // No size animation: in a dialog the first measure is narrower, and the rows would shrink into view.
        modifier = Modifier.fillMaxWidth(),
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
            if (content != null) {
                Spacer(modifier = Modifier.height(12.dp))
                content()
            }
        }
    }
}

// ─── Pages ──────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WelcomePage(role: PartnerRole?, onRoleChange: (PartnerRole) -> Unit, onHaveBackup: () -> Unit) {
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
                text = stringResource(R.string.onboarding_welcome_title),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.onboarding_welcome_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(28.dp))

            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                SelectableOptionCard(
                    shape = groupShape(0, 2),
                    icon = Icons.Outlined.WaterDrop,
                    title = stringResource(R.string.onboarding_role_tracker),
                    subtitle = stringResource(R.string.onboarding_role_tracker_sub),
                    selected = role == PartnerRole.TRACKER,
                    onClick = { onRoleChange(PartnerRole.TRACKER) },
                )
                SelectableOptionCard(
                    shape = groupShape(1, 2),
                    icon = Icons.Outlined.VolunteerActivism,
                    title = stringResource(R.string.onboarding_role_partner),
                    subtitle = stringResource(R.string.onboarding_role_partner_sub),
                    selected = role == PartnerRole.PARTNER,
                    onClick = { onRoleChange(PartnerRole.PARTNER) },
                )
            }
            Text(
                text = stringResource(R.string.onboarding_change_later),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
            TextButton(
                onClick = onHaveBackup,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .padding(top = 12.dp)
                    .heightIn(min = 48.dp),
            ) {
                Icon(Icons.Outlined.SettingsBackupRestore, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.onboarding_have_backup), textAlign = TextAlign.Center)
            }
        }
    }
}

/** Single-choice card for onboarding options, filled in when picked. */
@Composable
private fun SelectableOptionCard(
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PeriodDatePage(
    selectedDate: LocalDate?,
    noDate: Boolean,
    today: LocalDate,
    onDateSelected: (LocalDate) -> Unit,
    onNoDate: () -> Unit,
) {
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    if (showDatePicker) {
        SoleneDatePickerDialog(
            initialDate = selectedDate ?: today,
            onDateSelected = {
                onDateSelected(it)
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
            // Only days that have happened.
            allowed = today.minusYears(100)..today,
        )
    }

    PageColumn {
        PageHeader(
            icon = Icons.Outlined.CalendarMonth,
            shape = MaterialShapes.Cookie4Sided.toShape(),
            title = stringResource(R.string.onboarding_period_date_title),
            subtitle = stringResource(R.string.onboarding_period_date_sub),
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
            onClick = { showDatePicker = true },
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
                    Text(stringResource(R.string.onboarding_start_date), style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = selectedDate?.format(DateTimeFormatter.ofPattern(stringResource(R.string.onboarding_date_pattern)))
                            ?: stringResource(R.string.onboarding_tap_date),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        SelectableOptionCard(
            shape = HeroShape,
            icon = Icons.Outlined.HelpOutline,
            title = stringResource(R.string.onboarding_dont_remember),
            subtitle = stringResource(R.string.onboarding_dont_remember_sub),
            selected = noDate,
            onClick = onNoDate,
        )
    }
}

/** How many days, or still going, and how heavy each one was. Never a day after today. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PeriodLengthPage(uiState: OnboardingUiState, viewModel: OnboardingViewModel) {
    val start = uiState.lastPeriodDate ?: return
    val stillGoing = uiState.answers.stillGoing && uiState.canBeStillGoing
    val days = uiState.periodDays
    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.WaterDrop,
            shape = MaterialShapes.Sunny.toShape(),
            title = stringResource(R.string.onboarding_length_title),
            subtitle = stringResource(R.string.onboarding_length_sub),
            container = MaterialTheme.colorScheme.errorContainer,
            tint = MaterialTheme.colorScheme.onErrorContainer,
        )
        val rows = if (uiState.canBeStillGoing) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            GroupRow(
                shape = groupShape(0, rows),
                title = stringResource(R.string.onboarding_length_days),
                subtitle = pluralStringResource(R.plurals.settings_day_count, days, days),
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(
                            onClick = { viewModel.setPeriodLength(days - 1) },
                            enabled = !stillGoing && days > 1,
                        ) { Icon(Icons.Outlined.Remove, contentDescription = stringResource(R.string.onboarding_length_less)) }
                        FilledTonalIconButton(
                            onClick = { viewModel.setPeriodLength(days + 1) },
                            enabled = !stillGoing && days < uiState.daysSoFar,
                        ) { Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.onboarding_length_more)) }
                    }
                },
            )
            if (uiState.canBeStillGoing) {
                val label = stringResource(R.string.onboarding_still_going)
                GroupRow(
                    shape = groupShape(1, rows),
                    title = label,
                    subtitle = stringResource(R.string.onboarding_still_going_sub),
                    trailing = {
                        SettingsSwitch(
                            checked = stillGoing,
                            onCheckedChange = viewModel::setStillGoing,
                            modifier = Modifier
                                .padding(start = 12.dp)
                                .semantics { contentDescription = label },
                        )
                    },
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            for (index in 0 until days) {
                GroupRow(
                    shape = groupShape(index, days),
                    title = start.plusDays(index.toLong()).format(dateFormat),
                ) {
                    ChoicePills(
                        options = BleedingScore.entries,
                        selected = BleedingScore.entries.firstOrNull { it.score == uiState.answers.scores[index] },
                        label = { stringResource(it.labelRes) },
                        onSelect = { viewModel.setPeriodDayScore(index, it.score) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CycleLengthPage(uiState: OnboardingUiState, viewModel: OnboardingViewModel) {
    val cycleLength = uiState.answers.cycleLength
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.Loop,
            shape = MaterialShapes.Cookie6Sided.toShape(),
            title = stringResource(R.string.onboarding_cycle_title),
            subtitle = stringResource(R.string.onboarding_cycle_sub),
            container = MaterialTheme.colorScheme.tertiaryContainer,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
        )

        Surface(
            shape = HeroShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                OutlinedTextField(
                    value = cycleLength?.toString().orEmpty(),
                    onValueChange = { text ->
                        val digits = text.filter { it.isDigit() }.take(2)
                        viewModel.setCycleLength(digits.toIntOrNull())
                    },
                    label = { Text(stringResource(R.string.onboarding_usual_label)) },
                    placeholder = { Text(stringResource(R.string.onboarding_usual_placeholder)) },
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
                    var last by remember { mutableIntStateOf(cycleLength ?: CYCLE_LENGTH_RANGE.first) }
                    if (cycleLength != null) last = cycleLength
                    val label = stringResource(R.string.onboarding_usual_label)
                    Column(modifier = Modifier.padding(top = 16.dp)) {
                        Text(
                            text = stringResource(R.string.onboarding_last_days, last),
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Slider(
                            value = last.toFloat().coerceIn(CYCLE_LENGTH_RANGE.first.toFloat(), CYCLE_LENGTH_RANGE.last.toFloat()),
                            // Rounded: a plain toInt() turns 56.99 into 56, so some days couldn't be picked.
                            onValueChange = { viewModel.setCycleLength(it.roundToInt()) },
                            valueRange = CYCLE_LENGTH_RANGE.first.toFloat()..CYCLE_LENGTH_RANGE.last.toFloat(),
                            steps = CYCLE_LENGTH_RANGE.last - CYCLE_LENGTH_RANGE.first - 1,
                            modifier = Modifier.semantics { contentDescription = label },
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        SelectableOptionCard(
            shape = HeroShape,
            icon = Icons.Outlined.HelpOutline,
            title = stringResource(R.string.onboarding_not_sure),
            subtitle = stringResource(R.string.onboarding_not_sure_sub),
            selected = uiState.answers.cycleNotSure,
            onClick = { viewModel.setCycleNotSure(true) },
        )

        // Earlier lengths count back from the last period, so they need its date.
        if (uiState.lastPeriodDate != null) {
            Spacer(modifier = Modifier.height(12.dp))
            var open by rememberSaveable { mutableStateOf(uiState.answers.priorCycleLengthsText.isNotEmpty()) }
            Surface(
                shape = HeroShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                onClick = { open = !open },
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ShapeBadge(
                            icon = Icons.Outlined.History,
                            shape = MaterialShapes.Cookie4Sided.toShape(),
                            size = 44,
                            container = MaterialTheme.colorScheme.tertiaryContainer,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.onboarding_prior_title), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.onboarding_optional),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
                    }
                    if (open) {
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = uiState.answers.priorCycleLengthsText,
                            onValueChange = viewModel::setPriorCycleLengthsText,
                            label = { Text(stringResource(R.string.onboarding_prior_label)) },
                            placeholder = { Text(stringResource(R.string.onboarding_prior_placeholder)) },
                            supportingText = { Text(stringResource(R.string.onboarding_prior_help)) },
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

/** The period and daily reminder from Settings. Turning one on asks Android for notifications first. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RemindersPage(settingsState: SettingsUiState, settings: SettingsViewModel, pregnant: Boolean) {
    val permission = rememberReminderPermission(settings)
    SettingsTimePicker(settingsState, settings)
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.Notifications,
            shape = MaterialShapes.Puffy.toShape(),
            title = stringResource(R.string.onboarding_reminders_title),
            subtitle = stringResource(R.string.onboarding_reminders_sub),
            container = MaterialTheme.colorScheme.secondaryContainer,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        SettingsSection(title = null, tone = Tone.Secondary) {
            if (!permission.allowed && permission.denied) NotificationsOffRow()
            if (!pregnant) {
                SettingsToggleRow(
                    icon = Icons.Outlined.WaterDrop,
                    title = stringResource(R.string.settings_period_reminder),
                    subtitle = pluralStringResource(
                        R.plurals.settings_period_reminder_days,
                        settingsState.periodReminderDays,
                        settingsState.periodReminderDays,
                    ),
                    checked = settingsState.periodReminderEnabled,
                    onCheckedChange = { on -> if (on) permission.enable { settings.setPeriodReminder(true) } else settings.setPeriodReminder(false) },
                    badgeShape = MaterialShapes.Cookie9Sided,
                )
                if (settingsState.periodReminderEnabled) {
                    TimeChangeRow(
                        stringResource(R.string.settings_period_reminder_time),
                        settingsState.periodReminderTime,
                        TimePickerTarget.PERIOD,
                        settings,
                    )
                }
            }
            SettingsToggleRow(
                icon = Icons.Outlined.Notifications,
                title = stringResource(R.string.settings_daily_reminder),
                subtitle = stringResource(R.string.settings_daily_reminder_subtitle),
                checked = settingsState.dailyReminderEnabled,
                onCheckedChange = { on -> if (on) permission.enable { settings.setDailyReminder(true) } else settings.setDailyReminder(false) },
            )
            if (settingsState.dailyReminderEnabled) {
                TimeChangeRow(
                    stringResource(R.string.settings_daily_reminder_time),
                    settingsState.reminderTime,
                    TimePickerTarget.REMINDER,
                    settings,
                )
            }
        }
    }
}

private data class PermissionExplanation(
    @androidx.annotation.StringRes val titleRes: Int,
    @androidx.annotation.StringRes val summaryRes: Int,
    val icon: ImageVector,
    val titleArg: String? = null,
)

private val PERMISSION_EXPLANATIONS = listOf(
    PermissionExplanation(
        titleRes = R.string.onboarding_perm_notifications,
        summaryRes = R.string.onboarding_perm_notifications_body,
        icon = Icons.Outlined.Notifications,
    ),
    PermissionExplanation(
        titleRes = R.string.onboarding_perm_health,
        summaryRes = R.string.onboarding_perm_health_body,
        icon = Icons.Outlined.FavoriteBorder,
    ),
    PermissionExplanation(
        titleRes = R.string.onboarding_perm_bluetooth,
        summaryRes = R.string.onboarding_perm_bluetooth_body,
        icon = Icons.Outlined.Bluetooth,
    ),
    PermissionExplanation(
        titleRes = R.string.onboarding_perm_network,
        summaryRes = R.string.onboarding_perm_network_body,
        icon = Icons.Outlined.Wifi,
    ),
    PermissionExplanation(
        titleRes = R.string.onboarding_perm_camera,
        summaryRes = R.string.onboarding_perm_camera_body,
        icon = Icons.Outlined.PhotoCamera,
    ),
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PermissionsPage(
    biometricLabel: String,
    showNotificationPrompt: Boolean,
    onAllowNotifications: () -> Unit,
    onDismissNotificationPrompt: () -> Unit,
) {
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.VerifiedUser,
            shape = MaterialShapes.Puffy.toShape(),
            title = stringResource(R.string.onboarding_permissions_title),
            subtitle = stringResource(R.string.onboarding_permissions_sub),
            container = MaterialTheme.colorScheme.secondaryContainer,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )

        AnimatedVisibility(
            visible = showNotificationPrompt,
            enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) +
                fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(R.string.onboarding_allow_notifications_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.onboarding_allow_notifications_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(onClick = onAllowNotifications) {
                            Text(stringResource(R.string.onboarding_allow_notifications), textAlign = TextAlign.Center)
                        }
                        TextButton(onClick = onDismissNotificationPrompt) {
                            Text(stringResource(R.string.onboarding_not_now), textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }

        PermissionList(biometricLabel)
    }
}


/** Every permission Solene declares, and when it's asked for. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PermissionList(biometricLabel: String) {
    val explanations = PERMISSION_EXPLANATIONS + PermissionExplanation(
        titleRes = R.string.onboarding_perm_biometric,
        summaryRes = R.string.onboarding_perm_biometric_body,
        icon = Icons.Outlined.Fingerprint,
        titleArg = biometricLabel.replaceFirstChar(Char::uppercase),
    )
    val badgeShapes = remember {
        listOf(
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Heart,
            MaterialShapes.Cookie6Sided,
            MaterialShapes.Cookie4Sided,
            MaterialShapes.Sunny,
            MaterialShapes.Clover4Leaf,
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        for ((index, item) in explanations.withIndex()) {
            val title = if (item.titleArg == null) {
                stringResource(item.titleRes)
            } else {
                stringResource(item.titleRes, item.titleArg)
            }
            GroupRow(
                shape = groupShape(index, explanations.size),
                icon = item.icon,
                title = title,
                subtitle = stringResource(item.summaryRes),
                badgeShape = badgeShapes[index % badgeShapes.size].toShape(),
                badgeContainer = MaterialTheme.colorScheme.secondaryContainer,
                badgeTint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

/** App lock, screenshots and the plain icon from Settings. The permission list opens from here. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PrivacyPage(
    settingsState: SettingsUiState,
    settings: SettingsViewModel,
    biometricLabel: String,
    showPermissions: Boolean,
) {
    var permissionsOpen by rememberSaveable { mutableStateOf(false) }
    if (permissionsOpen) {
        AlertDialog(
            onDismissRequest = { permissionsOpen = false },
            // A step below the rows, so they read as cards and not as gaps.
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text(stringResource(R.string.onboarding_permissions_title)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.onboarding_permissions_sub), style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(16.dp))
                    PermissionList(biometricLabel)
                }
            },
            confirmButton = {
                TextButton(onClick = { permissionsOpen = false }) { Text(stringResource(R.string.onboarding_close)) }
            },
        )
    }
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.Lock,
            shape = MaterialShapes.Pentagon.toShape(),
            title = stringResource(R.string.onboarding_privacy_title),
            subtitle = stringResource(R.string.onboarding_privacy_sub),
            container = MaterialTheme.colorScheme.primaryContainer,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SettingsSection(title = null, tone = Tone.Primary) { AppLockSettingsRows() }
            SettingsSection(title = null, tone = Tone.Tertiary) {
                SettingsToggleRow(
                    icon = Icons.Outlined.VisibilityOff,
                    title = stringResource(R.string.settings_block_screenshots),
                    subtitle = stringResource(R.string.settings_block_screenshots_subtitle),
                    badgeShape = MaterialShapes.Ghostish,
                    checked = settingsState.blockScreenshots,
                    onCheckedChange = settings::setBlockScreenshots,
                )
                SettingsToggleRow(
                    icon = Icons.Outlined.Apps,
                    title = stringResource(R.string.settings_plain_icon),
                    subtitle = stringResource(R.string.onboarding_plain_icon_why),
                    badgeShape = MaterialShapes.Square,
                    checked = settingsState.plainAppIcon,
                    onCheckedChange = settings::setPlainAppIcon,
                    below = { LauncherIcons(plain = settingsState.plainAppIcon) },
                )
            }
            if (showPermissions) {
                SettingsSection(title = null, tone = Tone.Secondary) {
                    SettingsRow(
                        icon = Icons.Outlined.VerifiedUser,
                        title = stringResource(R.string.onboarding_permissions_row),
                        subtitle = stringResource(R.string.onboarding_permissions_row_sub),
                        badgeShape = MaterialShapes.Puffy,
                        onClick = { permissionsOpen = true },
                    )
                }
            }
        }
    }
}

/** Both launcher icons side by side, the one in use marked, so she knows which one to look for. */
@Composable
private fun LauncherIcons(plain: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.padding(top = 4.dp)) {
        LauncherIcon(label = stringResource(R.string.onboarding_icon_plain), current = plain) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorResource(R.color.launcher_plain_background)),
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_plain_foreground),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        LauncherIcon(label = stringResource(R.string.onboarding_icon_solene), current = !plain) {
            Image(
                painter = painterResource(R.mipmap.ic_launcher),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun LauncherIcon(label: String, current: Boolean, icon: @Composable () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.semantics(mergeDescendants = true) { selected = current },
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .then(
                    if (current) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier,
                ),
        ) { icon() }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShareWithPartnerPage(
    shareNow: Boolean,
    onShareNowChange: (Boolean) -> Unit,
) {
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.PeopleAlt,
            shape = MaterialShapes.Flower.toShape(),
            title = stringResource(R.string.onboarding_share_title),
            subtitle = stringResource(R.string.onboarding_share_sub),
            container = MaterialTheme.colorScheme.tertiaryContainer,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
        )

        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            SelectableOptionCard(
                shape = groupShape(0, 2),
                icon = Icons.Outlined.Schedule,
                title = stringResource(R.string.onboarding_maybe_later),
                subtitle = stringResource(R.string.onboarding_maybe_later_sub),
                selected = !shareNow,
                onClick = { onShareNowChange(false) },
            )
            SelectableOptionCard(
                shape = groupShape(1, 2),
                icon = Icons.Outlined.PeopleAlt,
                title = stringResource(R.string.onboarding_setup_now),
                subtitle = stringResource(R.string.onboarding_setup_now_sub),
                selected = shareNow,
                onClick = { onShareNowChange(true) },
            )
        }

        Text(
            text = stringResource(R.string.onboarding_share_later_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PartnerPairPage() {
    PageColumn {
        PageHeader(
            icon = Icons.Outlined.QrCodeScanner,
            shape = MaterialShapes.Flower.toShape(),
            title = stringResource(R.string.onboarding_pair_title),
            subtitle = stringResource(R.string.onboarding_pair_sub),
            container = MaterialTheme.colorScheme.primaryContainer,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )

        GroupRow(
            shape = HeroShape,
            icon = Icons.Outlined.QrCode2,
            title = stringResource(R.string.onboarding_how_to_pair),
            subtitle = stringResource(R.string.onboarding_how_to_pair_sub),
            badgeShape = MaterialShapes.Cookie9Sided.toShape(),
        )
    }
}
