package com.solene.app.ui.lock

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.graphics.shapes.Morph
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.applock.AppLockSession
import com.solene.app.data.applock.AppLockStore
import com.solene.app.data.applock.RELOCK_CHOICES
import com.solene.app.ui.components.SoleneButtonSmall
import com.solene.app.ui.settings.ChoicePills
import com.solene.app.ui.settings.SettingsRow
import com.solene.app.ui.settings.SettingsToggleRow
import com.solene.app.ui.settings.expressiveSpring
import com.solene.app.ui.settings.morphBackground
import com.solene.app.ui.settings.springyPress
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MIN_PIN = 4
private const val MAX_PIN = 8

enum class BiometricStatus { READY, NONE_ENROLLED, UNAVAILABLE }

internal fun biometricStatusFromCode(code: Int): BiometricStatus = when (code) {
    BiometricManager.BIOMETRIC_SUCCESS -> BiometricStatus.READY
    BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricStatus.NONE_ENROLLED
    else -> BiometricStatus.UNAVAILABLE
}

fun biometricStatus(context: Context): BiometricStatus =
    biometricStatusFromCode(BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK))

fun biometricAvailable(context: Context): Boolean =
    biometricStatus(context) == BiometricStatus.READY

@StringRes
internal fun biometricLabelRes(hasFingerprint: Boolean, hasOtherBiometric: Boolean): Int =
    if (hasFingerprint && !hasOtherBiometric) {
        R.string.lock_biometric_fingerprint
    } else {
        R.string.lock_biometric_fingerprint_or_face
    }

fun biometricLabel(context: Context): String {
    val pm = context.packageManager
    val hasFingerprint = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
    val hasOther = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
            pm.hasSystemFeature(PackageManager.FEATURE_FACE) ||
                pm.hasSystemFeature(PackageManager.FEATURE_IRIS)
        // API 28 has BiometricPrompt without standard face/iris feature flags, so keep the broader label.
        Build.VERSION.SDK_INT == Build.VERSION_CODES.P -> true
        else -> false
    }
    return context.getString(biometricLabelRes(hasFingerprint, hasOther))
}

internal data class EnrollTarget(val action: String, val authenticatorsExtra: Int?)

internal fun biometricEnrollTarget(sdkInt: Int = Build.VERSION.SDK_INT): EnrollTarget =
    if (sdkInt >= Build.VERSION_CODES.R) {
        EnrollTarget(Settings.ACTION_BIOMETRIC_ENROLL, BIOMETRIC_WEAK)
    } else {
        EnrollTarget(Settings.ACTION_SECURITY_SETTINGS, null)
    }

fun openBiometricEnrollSettings(context: Context) {
    val target = biometricEnrollTarget()
    val primary = Intent(target.action).apply {
        target.authenticatorsExtra?.let {
            putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, it)
        }
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val fallbacks = listOf(Settings.ACTION_SECURITY_SETTINGS, Settings.ACTION_SETTINGS)
        .filter { it != target.action }
        .map { action ->
            Intent(action).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    for (intent in listOf(primary) + fallbacks) {
        try {
            context.startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
            // Try the next settings screen if this OEM does not handle the intent.
        }
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

private fun promptBiometric(
    activity: FragmentActivity,
    title: String = activity.getString(R.string.lock_unlock_title),
    subtitle: String? = null,
    negativeButtonText: String = activity.getString(R.string.lock_use_pin),
    onSuccess: () -> Unit,
    onError: (String?) -> Unit = {},
) {
    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            val cancelled = errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                errorCode == BiometricPrompt.ERROR_CANCELED
            onError(if (cancelled) null else errString.toString().takeIf { it.isNotBlank() })
        }
    }
    val prompt = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .apply { if (subtitle != null) setSubtitle(subtitle) }
        .setAllowedAuthenticators(BIOMETRIC_WEAK)
        .setNegativeButtonText(negativeButtonText)
        .build()
    BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(prompt)
}

internal fun confirmBiometric(
    context: Context,
    label: String,
    onSuccess: () -> Unit,
    onError: (String?) -> Unit,
) {
    val activity = context.findFragmentActivity()
    if (activity == null) {
        onError(context.getString(R.string.lock_prompt_failed, label))
        return
    }
    promptBiometric(
        activity = activity,
        title = context.getString(R.string.lock_confirm_biometric, label),
        subtitle = context.getString(R.string.lock_pin_stays_backup),
        negativeButtonText = context.getString(R.string.lock_cancel),
        onSuccess = onSuccess,
        onError = onError,
    )
}

/**
 * Full-screen lock. MainActivity doesn't compose the app while this shows, so nothing is behind it.
 * It is a dialog window so back closes the app.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppLockScreen(activity: FragmentActivity, store: AppLockStore, useBiometric: Boolean) {
    Dialog(
        onDismissRequest = { activity.finish() },
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false),
    ) {
        val scope = rememberCoroutineScope()
        var pin by remember { mutableStateOf("") }
        var wrong by remember { mutableStateOf(false) }
        var checking by remember { mutableStateOf(false) }
        var loaded by remember { mutableStateOf(false) }
        val wait = rememberPinWait()
        val waitMs = wait.ms
        var biometricReady by remember { mutableStateOf(biometricAvailable(activity)) }
        val canBiometric = useBiometric && biometricReady
        val bioLabel = remember { biometricLabel(activity) }
        var biometricError by remember { mutableStateOf<String?>(null) }
        val inputEnabled = loaded && !checking && waitMs == 0L

        LaunchedEffect(Unit) {
            store.restoreAttempts(AppLockSession.attempts)
            wait.update()
            loaded = true
        }

        // Saves the cleared count before unlocking, since unlocking removes this screen and its scope.
        fun unlock() {
            scope.launch {
                AppLockSession.attempts.reset()
                store.saveAttempts(AppLockSession.attempts)
                AppLockSession.unlocked = true
            }
        }
        fun launchBiometric() {
            biometricError = null
            promptBiometric(
                activity = activity,
                onSuccess = ::unlock,
                onError = { biometricError = it },
            )
        }
        // On start, not resume: the prompt itself can pause the activity, and cancelling it
        // must not bring it straight back. Coming back to the app still locked asks again.
        LifecycleStartEffect(useBiometric) {
            biometricReady = biometricAvailable(activity)
            if (useBiometric && biometricReady) launchBiometric()
            onStopOrDispose {}
        }

        fun submit() {
            if (pin.length < MIN_PIN || !inputEnabled) return
            checking = true
            scope.launch {
                if (store.tryPin(pin)) {
                    AppLockSession.unlocked = true
                } else {
                    wait.update()
                    wrong = true
                }
                pin = ""
                checking = false
            }
        }

        val blobTransition = rememberInfiniteTransition(label = "lock_blob")
        val blobRotation by blobTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 28000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "lock_blob_rotation",
        )
        val blobShape = MaterialShapes.Cookie9Sided.toShape()
        val backspaceShape = MaterialShapes.Cookie4Sided.toShape()
        val unlockShape = MaterialShapes.Cookie6Sided.toShape()

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .size(320.dp)
                        .align(Alignment.TopEnd)
                        .offset(x = 90.dp, y = (-60).dp)
                        .graphicsLayer { rotationZ = blobRotation }
                        .clip(blobShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
                )
                Box(
                    modifier = Modifier
                        .size(220.dp)
                        .align(Alignment.BottomStart)
                        .offset(x = (-70).dp, y = 70.dp)
                        .graphicsLayer { rotationZ = -blobRotation * 0.7f }
                        .clip(MaterialShapes.Clover4Leaf.toShape())
                        .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.10f)),
                )

                // Centred when it fits, scrollable when large text pushes the keypad past the screen.
                BoxWithConstraints(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .heightIn(min = maxHeight)
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(MaterialShapes.Pentagon.toShape())
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.lock_enter_pin),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(18.dp))
                        PinShapeDots(length = pin.length)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = when {
                                waitMs > 0 -> pinWaitText(waitMs)
                                wrong -> stringResource(R.string.lock_wrong_pin)
                                biometricError != null -> biometricError.orEmpty()
                                else -> ""
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.heightIn(min = 24.dp),
                        )
                        Spacer(Modifier.height(14.dp))

                        listOf("123", "456", "789").forEach { row ->
                            Row {
                                row.forEach { digit ->
                                    PinPadKey(
                                        shape = CircleShape,
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        enabled = inputEnabled,
                                        onClick = {
                                            if (pin.length < MAX_PIN) pin += digit
                                            wrong = false
                                            biometricError = null
                                        },
                                    ) {
                                        Text(
                                            digit.toString(),
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PinPadKey(
                                shape = backspaceShape,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                enabled = inputEnabled,
                                onClick = { pin = pin.dropLast(1) },
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = stringResource(R.string.lock_delete))
                            }
                            PinPadKey(
                                shape = CircleShape,
                                containerColor = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                enabled = inputEnabled,
                                onClick = {
                                    if (pin.length < MAX_PIN) pin += "0"
                                    wrong = false
                                    biometricError = null
                                },
                            ) {
                                Text(
                                    "0",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            val submitEnabled = inputEnabled && pin.length >= MIN_PIN
                            PinPadKey(
                                shape = unlockShape,
                                containerColor = if (submitEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                contentColor = if (submitEnabled) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                },
                                enabled = submitEnabled,
                                onClick = ::submit,
                            ) {
                                Icon(Icons.Outlined.Check, contentDescription = stringResource(R.string.lock_unlock))
                            }
                        }
                        if (canBiometric) {
                            Spacer(Modifier.height(14.dp))
                            FilledTonalButton(
                                onClick = ::launchBiometric,
                                shapes = ButtonDefaults.shapes(),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                            ) {
                                Icon(Icons.Outlined.Fingerprint, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text(stringResource(R.string.lock_use_biometric, bioLabel), textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The wait after too many wrong PINs, counting down. Call [update] after a wrong one. */
private class PinWait {
    private var now by mutableLongStateOf(System.currentTimeMillis())
    val ms: Long get() = AppLockSession.attempts.remainingWaitMs(now)

    fun update() {
        now = System.currentTimeMillis()
    }
}

@Composable
private fun rememberPinWait(): PinWait {
    val wait = remember { PinWait() }
    LaunchedEffect(wait.ms > 0) {
        while (wait.ms > 0) {
            delay(250)
            wait.update()
        }
    }
    return wait
}

@Composable
private fun pinWaitText(waitMs: Long): String =
    stringResource(R.string.lock_pin_wait, ((waitMs + 999) / 1000).toInt())

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PinShapeDots(length: Int) {
    val slotCount = maxOf(MIN_PIN, length)
    val entered = stringResource(R.string.lock_digits_entered, length)
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie6Sided) }
    val filledColor = MaterialTheme.colorScheme.primary
    val emptyColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.25f)

    Row(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .animateContentSize(expressiveSpring())
            .semantics(mergeDescendants = true) {
                contentDescription = entered
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (index in 0 until slotCount) {
            val filled = index < length
            val morphProgress by animateFloatAsState(
                targetValue = if (filled) 1f else 0f,
                animationSpec = expressiveSpring(),
                label = "pin_dot_morph",
            )
            val dotSize by animateDpAsState(
                targetValue = if (filled) 20.dp else 12.dp,
                animationSpec = expressiveSpring(),
                label = "pin_dot_size",
            )
            val dotColor by animateColorAsState(
                targetValue = if (filled) filledColor else emptyColor,
                label = "pin_dot_color",
            )
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .morphBackground(morph = morph, color = dotColor, progress = { morphProgress }),
            )
        }
    }
}

@Composable
private fun PinPadKey(
    shape: Shape,
    containerColor: Color,
    contentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .padding(8.dp)
            .size(72.dp)
            .springyPress(interaction, pressedScale = 0.92f)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

internal enum class AppLockDialog { SET_PIN, OFFER_BIOMETRIC, TURN_OFF, CHANGE_PIN, NEW_PIN }

/** The app lock rows for the Privacy section in Settings. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppLockSettingsRows() {
    val context = LocalContext.current
    val store = remember { AppLockStore(context) }
    val settings by store.settings.collectAsStateWithLifecycle(initialValue = null)
    var bioStatus by remember { mutableStateOf(biometricStatus(context)) }
    val bioLabel = remember { biometricLabel(context) }
    val scope = rememberCoroutineScope()
    var dialog by rememberSaveable { mutableStateOf<AppLockDialog?>(null) }
    var biometricError by remember { mutableStateOf<String?>(null) }
    val enabled = settings?.enabled == true
    val unlockWith = stringResource(R.string.lock_unlock_with, bioLabel)

    LifecycleResumeEffect(Unit) {
        bioStatus = biometricStatus(context)
        onPauseOrDispose {}
    }

    SettingsToggleRow(
        icon = Icons.Outlined.Lock,
        title = stringResource(R.string.lock_title),
        subtitle = stringResource(R.string.lock_summary),
        badgeShape = MaterialShapes.Cookie6Sided,
        checked = enabled,
        onCheckedChange = { on ->
            biometricError = null
            if (settings != null) dialog = if (on) AppLockDialog.SET_PIN else AppLockDialog.TURN_OFF
        },
    )
    if (enabled) {
        when (bioStatus) {
            BiometricStatus.READY -> SettingsToggleRow(
                icon = Icons.Outlined.Fingerprint,
                title = unlockWith,
                subtitle = biometricError ?: stringResource(R.string.lock_unlock_without_typing),
                badgeShape = MaterialShapes.Clover4Leaf,
                checked = settings?.biometric == true,
                onCheckedChange = { on ->
                    biometricError = null
                    if (on) {
                        confirmBiometric(
                            context = context,
                            label = bioLabel,
                            onSuccess = { scope.launch { store.setBiometric(true) } },
                            onError = { biometricError = it },
                        )
                    } else {
                        scope.launch { store.setBiometric(false) }
                    }
                },
            )
            BiometricStatus.NONE_ENROLLED -> SettingsRow(
                icon = Icons.Outlined.Fingerprint,
                title = unlockWith,
                subtitle = stringResource(R.string.lock_add_biometric_first, bioLabel),
                badgeShape = MaterialShapes.Clover4Leaf,
                below = {
                    SoleneButtonSmall(onClick = { openBiometricEnrollSettings(context) }) {
                        Text(stringResource(R.string.lock_open_settings))
                    }
                },
            )
            BiometricStatus.UNAVAILABLE -> Unit
        }
        SettingsRow(
            icon = Icons.Outlined.Password,
            title = stringResource(R.string.lock_change_pin),
            badgeShape = MaterialShapes.Cookie4Sided,
            onClick = { dialog = AppLockDialog.CHANGE_PIN },
        )
        SettingsRow(
            icon = Icons.Outlined.Timer,
            title = stringResource(R.string.lock_again),
            subtitle = stringResource(R.string.lock_again_hint),
            badgeShape = MaterialShapes.Cookie9Sided,
            below = {
                ChoicePills(
                    options = RELOCK_CHOICES,
                    selected = settings?.relockSeconds,
                    label = { seconds ->
                        when {
                            seconds == 0 -> stringResource(R.string.lock_right_away)
                            seconds < 60 -> pluralStringResource(R.plurals.lock_seconds, seconds, seconds)
                            else -> pluralStringResource(R.plurals.lock_minutes, seconds / 60, seconds / 60)
                        }
                    },
                    onSelect = { scope.launch { store.setRelockSeconds(it) } },
                )
            },
        )
    }

    AppLockDialogs(
        dialog = dialog,
        store = store,
        biometricStatus = bioStatus,
        biometricLabel = bioLabel,
        onDialogChange = { dialog = it },
    )
}

/** Shared PIN + biometric offer dialogs used by both Settings and Onboarding. */
@Composable
internal fun AppLockDialogs(
    dialog: AppLockDialog?,
    store: AppLockStore,
    biometricStatus: BiometricStatus,
    biometricLabel: String,
    onDialogChange: (AppLockDialog?) -> Unit,
    onPinCreated: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    when (dialog) {
        AppLockDialog.SET_PIN -> SetPinDialog(
            onDismiss = { onDialogChange(null) },
            onConfirm = { pin ->
                // Unlock first so turning the lock on doesn't lock the screen right away.
                AppLockSession.unlocked = true
                scope.launch {
                    store.setPin(pin)
                    onPinCreated()
                    onDialogChange(
                        if (biometricStatus == BiometricStatus.READY) AppLockDialog.OFFER_BIOMETRIC else null,
                    )
                }
            },
        )
        AppLockDialog.OFFER_BIOMETRIC -> OfferBiometricDialog(
            store = store,
            label = biometricLabel,
            onDone = { onDialogChange(null) },
        )
        AppLockDialog.TURN_OFF -> CurrentPinDialog(
            store = store,
            title = R.string.lock_turn_off_title,
            confirm = R.string.lock_turn_off,
            onRight = {
                store.disable()
                onDialogChange(null)
            },
            onDismiss = { onDialogChange(null) },
        )
        AppLockDialog.CHANGE_PIN -> CurrentPinDialog(
            store = store,
            title = R.string.lock_change_pin,
            confirm = R.string.lock_next,
            onRight = { onDialogChange(AppLockDialog.NEW_PIN) },
            onDismiss = { onDialogChange(null) },
        )
        AppLockDialog.NEW_PIN -> SetPinDialog(
            title = R.string.lock_new_pin,
            confirm = R.string.lock_save,
            onDismiss = { onDialogChange(null) },
            onConfirm = { pin ->
                scope.launch {
                    store.setPin(pin)
                    onDialogChange(null)
                }
            },
        )
        null -> Unit
    }
}

@Composable
private fun SetPinDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    @StringRes title: Int = R.string.lock_set_pin,
    @StringRes confirm: Int = R.string.lock_turn_on,
) {
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val mismatch = again.isNotEmpty() && again.length >= pin.length && again != pin
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PinField(pin, { pin = it }, stringResource(R.string.lock_pin_hint))
                PinField(
                    again,
                    { again = it },
                    stringResource(R.string.lock_enter_again),
                    error = stringResource(R.string.lock_pins_dont_match).takeIf { mismatch },
                )
                Text(
                    stringResource(R.string.lock_forget_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    saving = true
                    onConfirm(pin)
                },
                enabled = !saving && pin.length >= MIN_PIN && pin == again,
            ) {
                Text(stringResource(confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(R.string.lock_cancel)) } },
    )
}

@Composable
private fun OfferBiometricDialog(store: AppLockStore, label: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDone,
        icon = { Icon(Icons.Outlined.Fingerprint, contentDescription = null) },
        title = { Text(stringResource(R.string.lock_unlock_with, label)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.lock_confirm_sensor_body, label),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (error != null) {
                    Text(
                        error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    error = null
                    confirmBiometric(
                        context = context,
                        label = label,
                        onSuccess = {
                            scope.launch {
                                store.setBiometric(true)
                                onDone()
                            }
                        },
                        onError = { error = it },
                    )
                },
            ) {
                Text(stringResource(if (error != null) R.string.lock_try_again else R.string.lock_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDone) { Text(stringResource(R.string.lock_pin_only)) }
        },
    )
}

/** Asks for the PIN she has now, with the same wait after wrong ones as the lock screen. */
@Composable
private fun CurrentPinDialog(
    store: AppLockStore,
    @StringRes title: Int,
    @StringRes confirm: Int,
    onRight: suspend () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    val wait = rememberPinWait()
    val waitMs = wait.ms
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            PinField(
                pin,
                { pin = it; wrong = false },
                stringResource(R.string.lock_current_pin),
                error = when {
                    waitMs > 0 -> pinWaitText(waitMs)
                    wrong -> stringResource(R.string.lock_wrong_pin)
                    else -> null
                },
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    checking = true
                    scope.launch {
                        if (store.tryPin(pin)) {
                            onRight()
                        } else {
                            wait.update()
                            wrong = true
                            checking = false
                        }
                    }
                },
                enabled = pin.length >= MIN_PIN && !checking && waitMs == 0L,
            ) { Text(stringResource(confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.lock_cancel)) } },
    )
}

@Composable
private fun PinField(value: String, onValueChange: (String) -> Unit, label: String, error: String? = null) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= MAX_PIN && it.all(Char::isDigit)) onValueChange(it) },
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        shape = MaterialTheme.shapes.large,
    )
}
