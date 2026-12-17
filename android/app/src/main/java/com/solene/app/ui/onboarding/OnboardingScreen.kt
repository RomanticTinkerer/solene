package com.solene.app.ui.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.graphics.shapes.Morph
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.applock.AppLockSettings
import com.solene.app.data.applock.AppLockStore
import com.solene.app.data.datastore.partnerPeriodHeadsUp
import com.solene.app.data.partner.PartnerRole
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.lock.AppLockDialog
import com.solene.app.ui.lock.AppLockDialogs
import com.solene.app.ui.lock.BiometricStatus
import com.solene.app.ui.lock.biometricLabel
import com.solene.app.ui.lock.biometricStatus
import com.solene.app.ui.lock.confirmBiometric
import com.solene.app.ui.lock.openBiometricEnrollSettings
import com.solene.app.ui.settings.SettingsSwitch
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * First-startup onboarding, granular, no stock cycle data.
 *
 * Tracker: Welcome, Last period start, Period flow, Cycle length, Ovulation timing,
 * Permissions, Privacy, Share with a partner.
 * Partner: Welcome, Permissions, Privacy, Pair with your partner.
 *
 * Styled in Material 3 Expressive: expressive motion and shapes are scoped to
 * this flow, so the rest of the app keeps its current theme.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(
    onComplete: (openPartnerAfter: Boolean) -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appLockStore = remember { AppLockStore(context) }
    val appLockSettings by appLockStore.settings.collectAsStateWithLifecycle(initialValue = null)
    var pinSetDuringOnboarding by rememberSaveable { mutableStateOf(false) }
    var bioStatus by remember { mutableStateOf(biometricStatus(context)) }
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

    LifecycleResumeEffect(Unit) {
        bioStatus = biometricStatus(context)
        onPauseOrDispose {}
    }

    LaunchedEffect(uiState.isCompleted) {
        if (uiState.isCompleted) onComplete(uiState.openPartnerAfterCompletion)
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
            val currentStep = uiState.currentStep
            StepProgress(
                page = uiState.currentPage,
                total = uiState.totalPages,
                isOptional = currentStep == OnboardingStep.OVULATION_TIMING ||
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
                when (uiState.steps.getOrElse(page) { OnboardingStep.WELCOME }) {
                    OnboardingStep.WELCOME -> WelcomePage(
                        role = uiState.role,
                        onRoleChange = viewModel::setRole,
                    )
                    OnboardingStep.PERIOD_DATE -> PeriodDatePage(
                        selectedDate = uiState.lastPeriodDate,
                        today = uiState.today,
                        showDatePicker = uiState.showDatePicker,
                        onToggleDatePicker = { viewModel.toggleDatePicker() },
                        onDateSelected = { viewModel.setLastPeriodDate(it) },
                    )
                    OnboardingStep.PERIOD_INTENSITY -> PeriodIntensityPage(
                        scores = uiState.periodDayScores,
                        onScoreChange = { day, score -> viewModel.setPeriodDayScore(day, score) },
                    )
                    OnboardingStep.CYCLE_INFO -> CycleInfoPage(
                        cycleLength = uiState.averageCycleLength,
                        priorCycleLengthsText = uiState.priorCycleLengthsText,
                        onCycleLengthChange = { viewModel.setCycleLength(it) },
                        onPriorLengthsChange = { viewModel.setPriorCycleLengthsText(it) },
                    )
                    OnboardingStep.OVULATION_TIMING -> OvulationTimingPage(
                        ovulationDay = uiState.typicalOvulationDay,
                        lutealLength = uiState.typicalLutealLength,
                        onOvulationChange = { viewModel.setTypicalOvulationDay(it) },
                        onLutealChange = { viewModel.setTypicalLutealLength(it) },
                    )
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
                        blockScreenshots = uiState.blockScreenshots,
                        onBlockScreenshotsChange = viewModel::setBlockScreenshots,
                        appLockStore = appLockStore,
                        appLockSettings = appLockSettings,
                        biometricStatus = bioStatus,
                        biometricLabel = bioLabel,
                        pinSetDuringOnboarding = pinSetDuringOnboarding,
                        onPinCreated = { pinSetDuringOnboarding = true },
                        onPinCleared = { pinSetDuringOnboarding = false },
                    )
                    OnboardingStep.SHARE_WITH_PARTNER -> ShareWithPartnerPage(
                        shareNow = uiState.shareWithPartnerNow,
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
                    OnboardingStep.PRIVACY -> stringResource(R.string.onboarding_not_now)
                    OnboardingStep.OVULATION_TIMING,
                    OnboardingStep.SHARE_WITH_PARTNER,
                    OnboardingStep.PAIR_WITH_PARTNER,
                    -> stringResource(R.string.onboarding_skip)
                    else -> null
                },
                onSkip = {
                    if (currentStep == OnboardingStep.PRIVACY && pinSetDuringOnboarding) {
                        pinSetDuringOnboarding = false
                        scope.launch { appLockStore.disable() }
                    }
                    viewModel.skipCurrentStep()
                },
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
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = onToggleDatePicker,
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate()
                        onDateSelected(date)
                    }
                }) { Text(stringResource(R.string.onboarding_ok)) }
            },
            dismissButton = {
                TextButton(onClick = onToggleDatePicker) { Text(stringResource(R.string.onboarding_cancel)) }
            },
        ) {
            DatePicker(state = datePickerState)
        }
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
                    Text(stringResource(R.string.onboarding_start_date), style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = selectedDate?.format(DateTimeFormatter.ofPattern(stringResource(R.string.onboarding_date_pattern)))
                            ?: stringResource(R.string.onboarding_tap_date),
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
            title = stringResource(R.string.onboarding_intensity_title),
            subtitle = stringResource(R.string.onboarding_intensity_sub),
            container = MaterialTheme.colorScheme.errorContainer,
            tint = MaterialTheme.colorScheme.onErrorContainer,
        )

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            for ((index, score) in scores.withIndex()) {
                val day = index + 1
                GroupRow(
                    shape = groupShape(index, scores.size),
                    title = stringResource(R.string.onboarding_day, day),
                    trailing = {
                        if (score > 0) {
                            Text(
                                text = stringResource(BleedingScore.entries.first { it.score == score }.labelRes),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                ) {
                    val shape = RoundedCornerShape(percent = 50)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        for (option in BleedingScore.entries) {
                            val flowLabel = stringResource(option.labelRes)
                            val dayFlow = stringResource(R.string.onboarding_day_flow, day, flowLabel)
                            ToggleButton(
                                checked = score == option.score,
                                onCheckedChange = { onScoreChange(index, option.score) },
                                shapes = ToggleButtonDefaults.shapes(shape, shape, shape),
                                colors = ToggleButtonDefaults.toggleButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .semantics {
                                        contentDescription = dayFlow
                                    },
                            ) {
                                Text(
                                    flowLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    softWrap = false,
                                )
                            }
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
            title = stringResource(R.string.onboarding_cycle_title),
            subtitle = stringResource(R.string.onboarding_cycle_sub),
            container = MaterialTheme.colorScheme.tertiaryContainer,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
        )

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            GroupRow(
                shape = groupShape(0, 2),
                icon = Icons.Outlined.Timelapse,
                title = stringResource(R.string.onboarding_usual_title),
                subtitle = stringResource(R.string.onboarding_usual_sub),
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
                    var last by remember { mutableIntStateOf(cycleLength ?: 28) }
                    if (cycleLength != null) last = cycleLength
                    Column(modifier = Modifier.padding(top = 16.dp)) {
                        Text(
                            text = stringResource(R.string.onboarding_last_days, last),
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        val usualCycleLabel = stringResource(R.string.onboarding_usual_cd)
                        Slider(
                            value = last.toFloat(),
                            onValueChange = { onCycleLengthChange(it.toInt()) },
                            valueRange = 18f..60f,
                            steps = 41,
                            modifier = Modifier.semantics { contentDescription = usualCycleLabel },
                        )
                    }
                }
            }

            GroupRow(
                shape = groupShape(1, 2),
                icon = Icons.Outlined.History,
                title = stringResource(R.string.onboarding_prior_title),
                subtitle = stringResource(R.string.onboarding_optional),
                badgeShape = MaterialShapes.Cookie4Sided.toShape(),
                badgeContainer = MaterialTheme.colorScheme.tertiaryContainer,
                badgeTint = MaterialTheme.colorScheme.onTertiaryContainer,
            ) {
                OutlinedTextField(
                    value = priorCycleLengthsText,
                    onValueChange = onPriorLengthsChange,
                    label = { Text(stringResource(R.string.onboarding_prior_label)) },
                    placeholder = { Text(stringResource(R.string.onboarding_prior_placeholder)) },
                    supportingText = {
                        Text(stringResource(R.string.onboarding_prior_help))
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
            title = stringResource(R.string.onboarding_ovulation_title),
            subtitle = stringResource(R.string.onboarding_ovulation_sub),
            container = MaterialTheme.colorScheme.secondaryContainer,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            GroupRow(
                shape = groupShape(0, 2),
                icon = Icons.Outlined.Egg,
                title = stringResource(R.string.onboarding_ovulation_day_title),
                subtitle = stringResource(R.string.onboarding_ovulation_day_sub),
                badgeShape = MaterialShapes.Clover4Leaf.toShape(),
                badgeContainer = MaterialTheme.colorScheme.secondaryContainer,
                badgeTint = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                OutlinedTextField(
                    value = ovulationDay?.toString().orEmpty(),
                    onValueChange = { onOvulationChange(it.toIntOrNull()) },
                    label = { Text(stringResource(R.string.onboarding_ovulation_day_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            GroupRow(
                shape = groupShape(1, 2),
                icon = Icons.Outlined.HourglassBottom,
                title = stringResource(R.string.onboarding_luteal_title),
                subtitle = stringResource(R.string.onboarding_luteal_sub),
                badgeShape = MaterialShapes.Sunny.toShape(),
                badgeContainer = MaterialTheme.colorScheme.secondaryContainer,
                badgeTint = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                OutlinedTextField(
                    value = lutealLength?.toString().orEmpty(),
                    onValueChange = { onLutealChange(it.toIntOrNull()) },
                    label = { Text(stringResource(R.string.onboarding_luteal_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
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
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PrivacyPage(
    blockScreenshots: Boolean,
    onBlockScreenshotsChange: (Boolean) -> Unit,
    appLockStore: AppLockStore,
    appLockSettings: AppLockSettings?,
    biometricStatus: BiometricStatus,
    biometricLabel: String,
    pinSetDuringOnboarding: Boolean,
    onPinCreated: () -> Unit,
    onPinCleared: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dialog by rememberSaveable { mutableStateOf<AppLockDialog?>(null) }
    var biometricError by remember { mutableStateOf<String?>(null) }
    val appLockEnabled = appLockSettings?.enabled == true
    val showBiometricRow = appLockEnabled && biometricStatus != BiometricStatus.UNAVAILABLE
    val rowCount = if (showBiometricRow) 3 else 2
    val blockScreenshotsLabel = stringResource(R.string.onboarding_block_screenshots)
    val lockPinLabel = stringResource(R.string.onboarding_lock_pin)
    val unlockWithLabel = stringResource(R.string.lock_unlock_with, biometricLabel)

    PageColumn {
        PageHeader(
            icon = Icons.Outlined.Lock,
            shape = MaterialShapes.Pentagon.toShape(),
            title = stringResource(R.string.onboarding_privacy_title),
            subtitle = stringResource(R.string.onboarding_privacy_sub),
            container = MaterialTheme.colorScheme.primaryContainer,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            GroupRow(
                shape = groupShape(0, rowCount),
                icon = Icons.Outlined.VisibilityOff,
                title = stringResource(R.string.onboarding_block_screenshots),
                subtitle = stringResource(R.string.onboarding_block_screenshots_sub),
                badgeShape = MaterialShapes.Ghostish.toShape(),
                trailing = {
                    SettingsSwitch(
                        checked = blockScreenshots,
                        onCheckedChange = onBlockScreenshotsChange,
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .semantics {
                                contentDescription = blockScreenshotsLabel
                            },
                    )
                },
            )
            GroupRow(
                shape = groupShape(1, rowCount),
                icon = Icons.Outlined.Lock,
                title = stringResource(R.string.onboarding_lock_pin),
                subtitle = if (appLockEnabled) {
                    stringResource(R.string.onboarding_pin_set)
                } else {
                    stringResource(R.string.onboarding_pin_optional)
                },
                badgeShape = MaterialShapes.Cookie6Sided.toShape(),
                trailing = {
                    SettingsSwitch(
                        checked = appLockEnabled,
                        enabled = appLockSettings != null,
                        onCheckedChange = { on ->
                            biometricError = null
                            if (on) {
                                dialog = AppLockDialog.SET_PIN
                            } else if (pinSetDuringOnboarding) {
                                onPinCleared()
                                scope.launch { appLockStore.disable() }
                            } else {
                                dialog = AppLockDialog.TURN_OFF
                            }
                        },
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .semantics { contentDescription = lockPinLabel },
                    )
                },
            )
            if (showBiometricRow) {
                when (biometricStatus) {
                    BiometricStatus.READY -> GroupRow(
                        shape = groupShape(2, rowCount),
                        icon = Icons.Outlined.Fingerprint,
                        title = stringResource(R.string.lock_unlock_with, biometricLabel),
                        subtitle = biometricError ?: stringResource(R.string.lock_unlock_without_typing),
                        badgeShape = MaterialShapes.Clover4Leaf.toShape(),
                        trailing = {
                            SettingsSwitch(
                                checked = appLockSettings?.biometric == true,
                                onCheckedChange = { on ->
                                    biometricError = null
                                    if (on) {
                                        confirmBiometric(
                                            context = context,
                                            label = biometricLabel,
                                            onSuccess = { scope.launch { appLockStore.setBiometric(true) } },
                                            onError = { biometricError = it },
                                        )
                                    } else {
                                        scope.launch { appLockStore.setBiometric(false) }
                                    }
                                },
                                modifier = Modifier
                                    .padding(start = 12.dp)
                                    .semantics { contentDescription = unlockWithLabel },
                            )
                        },
                    )
                    BiometricStatus.NONE_ENROLLED -> GroupRow(
                        shape = groupShape(2, rowCount),
                        icon = Icons.Outlined.Fingerprint,
                        title = unlockWithLabel,
                        subtitle = stringResource(R.string.lock_add_biometric_first, biometricLabel),
                        badgeShape = MaterialShapes.Clover4Leaf.toShape(),
                    ) {
                        SoleneButtonSmall(onClick = { openBiometricEnrollSettings(context) }) {
                            Text(stringResource(R.string.lock_open_settings))
                        }
                    }
                    BiometricStatus.UNAVAILABLE -> Unit
                }
            }
        }
    }

    AppLockDialogs(
        dialog = dialog,
        store = appLockStore,
        biometricStatus = biometricStatus,
        biometricLabel = biometricLabel,
        onDialogChange = { dialog = it },
        onPinCreated = onPinCreated,
    )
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
