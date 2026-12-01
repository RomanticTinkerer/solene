package com.solene.app.ui.lock

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solene.app.data.applock.AppLockSession
import com.solene.app.data.applock.AppLockStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MIN_PIN = 4
private const val MAX_PIN = 8

fun biometricAvailable(context: Context): Boolean =
    BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

private fun promptBiometric(activity: FragmentActivity, onSuccess: () -> Unit) {
    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
    }
    BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock")
            .setAllowedAuthenticators(BIOMETRIC_WEAK)
            .setNegativeButtonText("Use PIN")
            .build(),
    )
}

/**
 * Full-screen lock. It is a dialog window so it also covers any dialog the app had open,
 * and back closes the app instead of reaching the screens behind it.
 */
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
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        val waitMs = AppLockSession.attempts.remainingWaitMs(now)
        val canBiometric = useBiometric && remember { biometricAvailable(activity) }
        val inputEnabled = loaded && !checking && waitMs == 0L

        LaunchedEffect(Unit) {
            store.restoreAttempts(AppLockSession.attempts)
            now = System.currentTimeMillis()
            loaded = true
        }
        LaunchedEffect(waitMs > 0) {
            while (AppLockSession.attempts.remainingWaitMs(now) > 0) {
                delay(250)
                now = System.currentTimeMillis()
            }
        }

        // Saves the cleared count before unlocking, since unlocking removes this screen and its scope.
        fun unlock() {
            scope.launch {
                AppLockSession.attempts.reset()
                store.saveAttempts(AppLockSession.attempts)
                AppLockSession.unlocked = true
            }
        }
        // On start, not resume: the prompt itself can pause the activity, and cancelling it
        // must not bring it straight back. Coming back to the app still locked asks again.
        LifecycleStartEffect(canBiometric) {
            if (canBiometric) promptBiometric(activity, ::unlock)
            onStopOrDispose {}
        }

        fun submit() {
            if (pin.length < MIN_PIN || !inputEnabled) return
            checking = true
            scope.launch {
                if (store.checkPin(pin)) {
                    unlock()
                } else {
                    now = System.currentTimeMillis()
                    AppLockSession.attempts.recordFailure(now)
                    store.saveAttempts(AppLockSession.attempts)
                    wrong = true
                }
                pin = ""
                checking = false
            }
        }

        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text("Enter your PIN", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "● ".repeat(pin.length).trim(),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .semantics { contentDescription = "${pin.length} digits entered" },
                )
                Text(
                    text = when {
                        waitMs > 0 -> "Too many wrong PINs. Try again in ${(waitMs + 999) / 1000} s."
                        wrong -> "Wrong PIN"
                        else -> ""
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.heightIn(min = 24.dp),
                )
                Spacer(Modifier.height(16.dp))

                val keyModifier = Modifier.padding(8.dp).size(72.dp)
                listOf("123", "456", "789").forEach { row ->
                    Row {
                        row.forEach { digit ->
                            FilledTonalButton(
                                onClick = { if (pin.length < MAX_PIN) pin += digit; wrong = false },
                                enabled = inputEnabled,
                                shape = CircleShape,
                                contentPadding = PaddingValues(0.dp),
                                modifier = keyModifier,
                            ) { Text(digit.toString(), style = MaterialTheme.typography.headlineSmall) }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { pin = pin.dropLast(1) }, enabled = inputEnabled, modifier = keyModifier) {
                        Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = "Delete")
                    }
                    FilledTonalButton(
                        onClick = { if (pin.length < MAX_PIN) pin += "0"; wrong = false },
                        enabled = inputEnabled,
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp),
                        modifier = keyModifier,
                    ) { Text("0", style = MaterialTheme.typography.headlineSmall) }
                    IconButton(
                        onClick = ::submit,
                        enabled = inputEnabled && pin.length >= MIN_PIN,
                        modifier = keyModifier,
                    ) {
                        Icon(Icons.Outlined.Check, contentDescription = "Unlock")
                    }
                }
                if (canBiometric) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { promptBiometric(activity, ::unlock) }) {
                        Icon(Icons.Outlined.Fingerprint, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("Use fingerprint or face")
                    }
                }
            }
        }
    }
}

private enum class PinDialog { SET, TURN_OFF }

/** The app lock rows for the Privacy card in Settings, including the divider above them. */
@Composable
fun AppLockSettingsRows() {
    val context = LocalContext.current
    val store = remember { AppLockStore(context) }
    val settings by store.settings.collectAsStateWithLifecycle(initialValue = null)
    val canBiometric = remember { biometricAvailable(context) }
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<PinDialog?>(null) }
    val enabled = settings?.enabled == true

    SettingsDivider()
    ListItem(
        headlineContent = { Text("App lock", style = MaterialTheme.typography.bodyLarge) },
        supportingContent = {
            Text(
                "Ask for a PIN when you open Solene or come back to it after 30 seconds.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingContent = {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        },
        trailingContent = {
            Switch(
                checked = enabled,
                onCheckedChange = { dialog = if (it) PinDialog.SET else PinDialog.TURN_OFF },
                enabled = settings != null,
                modifier = Modifier.semantics { contentDescription = "App lock" },
            )
        },
    )
    if (enabled && canBiometric) {
        SettingsDivider()
        ListItem(
            headlineContent = { Text("Use fingerprint or face", style = MaterialTheme.typography.bodyLarge) },
            supportingContent = {
                Text(
                    "Unlock without typing your PIN.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            leadingContent = {
                Icon(Icons.Outlined.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            },
            trailingContent = {
                Switch(
                    checked = settings?.biometric == true,
                    onCheckedChange = { on -> scope.launch { store.setBiometric(on) } },
                    modifier = Modifier.semantics { contentDescription = "Use fingerprint or face" },
                )
            },
        )
    }

    when (dialog) {
        PinDialog.SET -> SetPinDialog(
            onDismiss = { dialog = null },
            onConfirm = { pin ->
                // Unlock first so turning the lock on doesn't lock the screen right away.
                AppLockSession.unlocked = true
                dialog = null
                scope.launch { store.setPin(pin) }
            },
        )
        PinDialog.TURN_OFF -> TurnOffDialog(store = store, onDone = { dialog = null })
        null -> Unit
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun SetPinDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val mismatch = again.isNotEmpty() && again.length >= pin.length && again != pin
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set a PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PinField(pin, { pin = it }, "PIN, 4 to 8 digits")
                PinField(again, { again = it }, "Enter it again", error = "PINs don't match".takeIf { mismatch })
                Text(
                    "If you forget your PIN you will need to clear the app's data.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(pin) }, enabled = pin.length >= MIN_PIN && pin == again) {
                Text("Turn on")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun TurnOffDialog(store: AppLockStore, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Turn off app lock") },
        text = {
            PinField(pin, { pin = it; wrong = false }, "Current PIN", error = "Wrong PIN".takeIf { wrong })
        },
        confirmButton = {
            TextButton(
                onClick = {
                    checking = true
                    scope.launch {
                        if (store.checkPin(pin)) {
                            store.disable()
                            onDone()
                        } else {
                            wrong = true
                            checking = false
                        }
                    }
                },
                enabled = pin.length >= MIN_PIN && !checking,
            ) { Text("Turn off") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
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
    )
}
