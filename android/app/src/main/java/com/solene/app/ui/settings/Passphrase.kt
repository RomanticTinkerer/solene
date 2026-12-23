package com.solene.app.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.solene.app.R

private const val MIN_BACKUP_PASSPHRASE = 6

/** A new passphrase while it's being typed, twice. Only ever in memory. */
internal class PassphraseDraft {
    var text by mutableStateOf("")
    var again by mutableStateOf("")
    var visible by mutableStateOf(false)

    val tooShort get() = text.isNotEmpty() && text.length < MIN_BACKUP_PASSPHRASE

    /** Left empty, or long enough and the same twice. */
    val isDone get() = text == again && !tooShort

    fun clear() {
        text = ""
        again = ""
        visible = false
    }
}

@Composable
internal fun PassphraseFields(draft: PassphraseDraft) {
    PassphraseField(
        value = draft.text,
        onValueChange = { draft.text = it },
        label = stringResource(R.string.settings_passphrase_optional),
        visible = draft.visible,
        onToggleVisible = { draft.visible = !draft.visible },
        error = stringResource(R.string.settings_passphrase_short).takeIf { draft.tooShort },
    )
    PassphraseField(
        value = draft.again,
        onValueChange = { draft.again = it },
        label = stringResource(R.string.settings_confirm_passphrase),
        visible = draft.visible,
        onToggleVisible = { draft.visible = !draft.visible },
        error = stringResource(R.string.settings_passphrase_mismatch)
            .takeIf { draft.again.isNotEmpty() && draft.again != draft.text },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PassphraseField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    error: String? = null,
    hint: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = (error ?: hint)?.let { message -> { Text(message) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = onToggleVisible) {
                Icon(
                    imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = stringResource(if (visible) R.string.settings_hide_passphrase else R.string.settings_show_passphrase),
                )
            }
        },
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    )
}
