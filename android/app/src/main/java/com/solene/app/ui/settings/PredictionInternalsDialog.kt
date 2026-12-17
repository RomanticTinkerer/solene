package com.solene.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.prediction.PredictionInternals
import com.solene.app.data.prediction.PredictionPolicy
import com.solene.app.data.prediction.PredictionSource
import java.util.Locale

/** Read-only dump of how the current prediction was made. */
@Composable
internal fun PredictionInternalsDialog(internals: PredictionInternals?, showOvulation: Boolean, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_close)) } },
        icon = { Icon(Icons.Outlined.Insights, contentDescription = null) },
        title = { Text(stringResource(R.string.settings_predict_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (internals == null) {
                    Text(stringResource(R.string.settings_predict_empty))
                    return@Column
                }
                val p = internals.prediction
                val missing = stringResource(R.string.settings_predict_missing)
                Heading(stringResource(R.string.settings_predict_policy))
                Field(stringResource(R.string.settings_predict_active), internals.policy.label())
                Note(internals.lengthReason)
                Field(stringResource(R.string.settings_predict_completed), internals.completedCycles.toString())

                Heading(stringResource(R.string.settings_predict_cycle_length))
                Field(stringResource(R.string.settings_predict_predicted), stringResource(R.string.settings_predict_days_value, p.predictedCycleLength))
                Field(stringResource(R.string.settings_predict_source), p.lengthSource.label())
                Field(stringResource(R.string.settings_predict_next_period), p.predictedNextPeriod.toString())
                val modelUse = stringResource(
                    if (p.lengthSource == PredictionSource.MODEL) R.string.settings_predict_used else R.string.settings_predict_not_used,
                )
                Field(
                    stringResource(R.string.settings_predict_model_output),
                    internals.modelLength?.let { stringResource(R.string.settings_predict_model_value, it.fmt(), modelUse) }
                        ?: stringResource(R.string.settings_predict_not_run),
                )
                Field(
                    stringResource(R.string.settings_predict_recent_median),
                    internals.recentMedian?.let { stringResource(R.string.settings_predict_days_number, it.toString()) }
                        ?: stringResource(R.string.settings_predict_none_yet),
                )

                if (showOvulation) {
                    Heading(stringResource(R.string.settings_predict_ovulation))
                    Field(stringResource(R.string.settings_predict_ovulation_day), p.predictedOvulationDay.toString())
                    Field(stringResource(R.string.settings_predict_source), p.ovulationSource.label())
                }

                Heading(stringResource(R.string.settings_predict_features))
                internals.features.forEach { (name, value) -> Field(name, value?.fmt() ?: missing) }
                Note(stringResource(R.string.settings_predict_missing_note))

                Heading(stringResource(R.string.settings_predict_held_out))
                val heldOut = internals.heldOut
                if (heldOut == null) {
                    Note(stringResource(R.string.settings_predict_no_scores))
                } else {
                    Field(
                        stringResource(R.string.settings_predict_mae),
                        heldOut.mae?.let { stringResource(R.string.settings_predict_days_number, it.fmt()) } ?: missing,
                    )
                    Field(stringResource(R.string.settings_predict_rmse), stringResource(R.string.settings_predict_days_number, heldOut.rmse.fmt()))
                }

                Heading(stringResource(R.string.settings_predict_backtest))
                val backtest = internals.backtest
                if (backtest == null || backtest.checks.isEmpty()) {
                    Note(stringResource(R.string.settings_predict_no_backtest))
                } else {
                    Field(stringResource(R.string.settings_predict_run_with), backtest.policy.label())
                    Field(stringResource(R.string.settings_predict_checks), backtest.checks.size.toString())
                    Field(
                        stringResource(R.string.settings_predict_within),
                        stringResource(R.string.settings_predict_within_value, backtest.withinTwoDays, backtest.checks.size),
                    )
                    Field(
                        stringResource(R.string.settings_predict_mean_miss),
                        stringResource(R.string.settings_predict_days_number, backtest.meanAbsoluteError.fmt()),
                    )
                }
            }
        },
    )
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun Field(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun Double.fmt() = String.format(Locale.US, "%.2f", this)

@Composable
private fun PredictionPolicy.label(): String = when (this) {
    PredictionPolicy.AUTO -> stringResource(R.string.settings_policy_auto)
    PredictionPolicy.PREFER_MODEL -> stringResource(R.string.settings_policy_model)
    PredictionPolicy.PREFER_MEAN -> stringResource(R.string.settings_policy_mean)
}

@Composable
private fun PredictionSource.label(): String = when (this) {
    PredictionSource.MEASURED -> stringResource(R.string.settings_source_measured)
    PredictionSource.LH_TEST -> stringResource(R.string.settings_source_lh)
    PredictionSource.MODEL -> stringResource(R.string.settings_source_model)
    PredictionSource.USER_AVERAGE -> stringResource(R.string.settings_source_user_average)
    PredictionSource.USER_ENTERED -> stringResource(R.string.settings_source_user_entered)
    PredictionSource.LUTEAL_ESTIMATE -> stringResource(R.string.settings_source_luteal)
}
