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

            ValidationBanner(uiState.validationMessage)

            val isLast = uiState.currentPage == uiState.totalPages - 1
            val pairing = currentStep == OnboardingStep.PAIR_WITH_PARTNER
            BottomActions(
                showBack = uiState.currentPage > 0,
                primaryLabel = when {
                    pairing -> "Open pairing"
                    isLast -> "Done"
                    uiState.currentPage == 0 -> "Get started"
                    else -> "Next"
                },
                primaryIcon = if (isLast && !pairing) Icons.Filled.Check else Icons.AutoMirrored.Filled.ArrowForward,
                onBack = { viewModel.previousPage() },
                onPrimary = { if (isLast) viewModel.completeOnboarding() else viewModel.nextPage() },
                skipLabel = when (currentStep) {
                    OnboardingStep.PRIVACY -> "Not now"
                    OnboardingStep.OVULATION_TIMING,
                    OnboardingStep.SHARE_WITH_PARTNER,
                    OnboardingStep.PAIR_WITH_PARTNER,
                    -> "Skip"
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
                text = "Step ${page + 1} of $total",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            if (isOptional) {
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
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
                SelectableOptionCard(
                    shape = groupShape(0, 2),
                    icon = Icons.Outlined.WaterDrop,
                    title = "I track my cycle",
                    subtitle = "Log your periods and see your predictions",
                    selected = role == PartnerRole.TRACKER,
                    onClick = { onRoleChange(PartnerRole.TRACKER) },
                )
                SelectableOptionCard(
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
                    val shape = RoundedCornerShape(percent = 50)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        BleedingScore.entries.forEach { option ->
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
                                        contentDescription = "Day $day, ${option.label}"
                                    },
                            ) {
                                Text(
                                    option.label,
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

private data class PermissionExplanation(
    val title: String,
    val summary: String,
    val icon: ImageVector,
)

private val PERMISSION_EXPLANATIONS = listOf(
    PermissionExplanation(
        title = "Notifications",
        summary = "So we can remind you about your period, pill, or temperature, and keep alarms after a phone restart. Only asked if you turn reminders on.",
        icon = Icons.Outlined.Notifications,
    ),
    PermissionExplanation(
        title = "Health Connect",
        summary = "Only if you want to bring in sleep, steps, heart rate, temperature, or cycle data from your watch or other apps, or copy your periods there. Asked only when you turn it on.",
        icon = Icons.Outlined.FavoriteBorder,
    ),
    PermissionExplanation(
        title = "Bluetooth",
        summary = "Only for partner sharing, to send updates to the one phone you paired. We only ask if you turn sharing on. On Android 11 and older, Android groups Bluetooth scanning under location.",
        icon = Icons.Outlined.Bluetooth,
    ),
    PermissionExplanation(
        title = "Local network and Wi-Fi",
        summary = "Only for partner sharing over your home Wi-Fi. Android grants this when you install the app, but Solene never connects to anything unless you pair a phone, and even then it only talks to that phone on your local network.",
        icon = Icons.Outlined.Wifi,
    ),
    PermissionExplanation(
        title = "Camera",
        summary = "Only to scan your partner's code. We only ask when you tap Scan.",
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
    val explanations = remember(biometricLabel) {
        PERMISSION_EXPLANATIONS + PermissionExplanation(
            title = "${biometricLabel.replaceFirstChar(Char::uppercase)} unlock",
            summary = "Only if you turn on App lock.",
            icon = Icons.Outlined.Fingerprint,
        )
    }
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
            title = "Permissions",
            subtitle = "Solene keeps your data on this phone. Here is every permission the app declares and when we ask.",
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
                    Text("Allow notifications?", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Your reminders are turned on. Allow notifications so they can show up.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(onClick = onAllowNotifications) {
                            Text("Allow notifications", textAlign = TextAlign.Center)
                        }
                        TextButton(onClick = onDismissNotificationPrompt) {
                            Text("Not now", textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            explanations.forEachIndexed { index, item ->
                GroupRow(
                    shape = groupShape(index, explanations.size),
                    icon = item.icon,
                    title = item.title,
                    subtitle = item.summary,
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

    PageColumn {
        PageHeader(
            icon = Icons.Outlined.Lock,
            shape = MaterialShapes.Pentagon.toShape(),
            title = "Keep Solene private",
            subtitle = "Choose how Solene hides your screen and locks the app. You can change these anytime in Settings.",
            container = MaterialTheme.colorScheme.primaryContainer,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            GroupRow(
                shape = groupShape(0, rowCount),
                icon = Icons.Outlined.VisibilityOff,
                title = "Block screenshots, screen recording and screen sharing",
                subtitle = "Other apps and people watching your screen see a blank window, and Recents shows no preview.",
                badgeShape = MaterialShapes.Ghostish.toShape(),
                trailing = {
                    SettingsSwitch(
                        checked = blockScreenshots,
                        onCheckedChange = onBlockScreenshotsChange,
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .semantics {
                                contentDescription = "Block screenshots, screen recording and screen sharing"
                            },
                    )
                },
            )
            GroupRow(
                shape = groupShape(1, rowCount),
                icon = Icons.Outlined.Lock,
                title = "Lock Solene with a PIN",
                subtitle = if (appLockEnabled) {
                    "PIN set. Solene locks after 30 seconds in the background."
                } else {
                    "Optional. Ask for a PIN when you open Solene."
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
                            .semantics { contentDescription = "Lock Solene with a PIN" },
                    )
                },
            )
            if (showBiometricRow) {
                when (biometricStatus) {
                    BiometricStatus.READY -> GroupRow(
                        shape = groupShape(2, rowCount),
                        icon = Icons.Outlined.Fingerprint,
                        title = "Unlock with $biometricLabel",
                        subtitle = biometricError ?: "Unlock without typing your PIN. Your PIN stays as a backup.",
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
                                    .semantics { contentDescription = "Unlock with $biometricLabel" },
                            )
                        },
                    )
                    BiometricStatus.NONE_ENROLLED -> GroupRow(
                        shape = groupShape(2, rowCount),
                        icon = Icons.Outlined.Fingerprint,
                        title = "Unlock with $biometricLabel",
                        subtitle = "Add a $biometricLabel in your phone's settings first.",
                        badgeShape = MaterialShapes.Clover4Leaf.toShape(),
                    ) {
                        SoleneButtonSmall(onClick = { openBiometricEnrollSettings(context) }) {
                            Text("Open settings")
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
            title = "Share with a partner?",
            subtitle = "Send encrypted updates to one paired phone over local Wi-Fi, Bluetooth, or a code.",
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
                title = "Maybe later",
                subtitle = "Leave sharing off for now",
                selected = !shareNow,
                onClick = { onShareNowChange(false) },
            )
            SelectableOptionCard(
                shape = groupShape(1, 2),
                icon = Icons.Outlined.PeopleAlt,
                title = "Set it up now",
                subtitle = "Open Partner sharing after setup finishes",
                selected = shareNow,
                onClick = { onShareNowChange(true) },
            )
        }

        Text(
            text = "You can turn this on anytime from the You tab or Settings.",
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
            title = "Pair with your partner",
            subtitle = "Pair once before you can see what they share with you.",
            container = MaterialTheme.colorScheme.primaryContainer,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )

        GroupRow(
            shape = HeroShape,
            icon = Icons.Outlined.QrCode2,
            title = "How to pair",
            subtitle = "Ask them to open Solene, go to Partner sharing and show you their code.",
            badgeShape = MaterialShapes.Cookie9Sided.toShape(),
        )
    }
}
