package com.solene.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.solene.app.data.pregnancy.Postpartum

/** Choices in the end-pregnancy dialog. "Prefer not to say" stores no outcome, same as no choice. */
val pregnancyOutcomeChoices = listOf(
    "Baby was born" to Postpartum.BIRTH,
    "Pregnancy loss" to Postpartum.LOSS,
    "Prefer not to say" to null,
)

@Composable
fun PregnancyOutcomePicker(selected: String?, onSelect: (String) -> Unit) {
    Column(Modifier.selectableGroup()) {
        Text(
            text = "How did the pregnancy end? (optional)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        pregnancyOutcomeChoices.forEach { (label, _) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(selected = label == selected, role = Role.RadioButton, onClick = { onSelect(label) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = label == selected, onClick = null)
                Text(text = label, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
