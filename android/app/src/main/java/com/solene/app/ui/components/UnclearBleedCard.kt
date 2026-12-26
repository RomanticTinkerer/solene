package com.solene.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.text.monthDay
import com.solene.app.ui.settings.RadioLine
import java.time.temporal.ChronoUnit

/**
 * Asks which of two bleeds close together was her period, on Home and on the Calendar.
 * [bothCount] is true when the later one counts too, because she said her period started there.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UnclearBleedCard(
    bleed: CycleHistory.UnclearBleed,
    bothCount: Boolean,
    onSave: (earlierWasPeriod: Boolean, laterWasPeriod: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 0 is the earlier one, 1 the later one, 2 both.
    var picked by rememberSaveable(bleed.earlier, bleed.later) { mutableStateOf<Int?>(null) }
    val earlier = bleed.earlier.monthDay()
    val later = bleed.later.monthDay()
    val apart = ChronoUnit.DAYS.between(bleed.earlier, bleed.later).toInt()
    ExpressiveCard(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        icon = Icons.Outlined.WaterDrop,
        iconShape = MaterialShapes.Cookie7Sided.toShape(),
        badgeColor = MaterialTheme.colorScheme.primary,
        onBadgeColor = MaterialTheme.colorScheme.onPrimary,
        title = stringResource(R.string.unclear_bleed_title),
    ) {
        Text(
            text = stringResource(
                if (bothCount) R.string.unclear_bleed_text_both else R.string.unclear_bleed_text,
                earlier,
                later,
                apart,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.selectableGroup()) {
            listOf(earlier, later, stringResource(R.string.unclear_bleed_both)).forEachIndexed { i, label ->
                RadioLine(label, selected = picked == i, onClick = { picked = i })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Button(
                onClick = { picked?.let { onSave(it != 1, it != 0) } },
                enabled = picked != null,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.unclear_bleed_save))
            }
        }
    }
}
