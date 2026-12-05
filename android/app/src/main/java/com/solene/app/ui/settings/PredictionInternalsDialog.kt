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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solene.app.data.prediction.PredictionInternals
import com.solene.app.data.prediction.PredictionPolicy
import com.solene.app.data.prediction.PredictionSource
import java.util.Locale

/** Read-only dump of how the current prediction was made. */
@Composable
internal fun PredictionInternalsDialog(internals: PredictionInternals?, showOvulation: Boolean, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        icon = { Icon(Icons.Outlined.Insights, contentDescription = null) },
        title = { Text("Prediction internals") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (internals == null) {
                    Text("No prediction right now. Log a period first, or end pregnancy mode.")
                    return@Column
                }
                val p = internals.prediction
                Heading("Policy")
                Field("Active", internals.policy.label)
                Note(internals.lengthReason)
                Field("Completed cycles", internals.completedCycles.toString())

                Heading("Cycle length")
                Field("Predicted", "${p.predictedCycleLength} days")
                Field("Source", p.lengthSource.label)
                Field("Next period", p.predictedNextPeriod.toString())
                val modelUse = if (p.lengthSource == PredictionSource.MODEL) "used" else "not used"
                Field("Model output", internals.modelLength?.let { "${it.fmt()} days, $modelUse" } ?: "not run")
                Field("Recent median", internals.recentMedian?.let { "$it days" } ?: "none yet")

                if (showOvulation) {
                    Heading("Ovulation")
                    Field("Predicted day", p.predictedOvulationDay.toString())
                    Field("Source", p.ovulationSource.label)
                }

                Heading("Model features")
                internals.features.forEach { (name, value) -> Field(name, value?.fmt() ?: "missing") }
                Note("Missing features take each tree's learned missing branch.")

                Heading("Held-out scores")
                val heldOut = internals.heldOut
                if (heldOut == null) {
                    Note("No scores in cycle_length_meta.json.")
                } else {
                    Field("MAE", heldOut.mae?.let { "${it.fmt()} days" } ?: "missing")
                    Field("RMSE", "${heldOut.rmse.fmt()} days")
                }

                Heading("Backtest on your cycles")
                val backtest = internals.backtest
                if (backtest == null || backtest.checks.isEmpty()) {
                    Note("No logged cycle to replay yet.")
                } else {
                    Field("Run with", backtest.policy.label)
                    Field("Checks", backtest.checks.size.toString())
                    Field("Within 2 days", "${backtest.withinTwoDays} of ${backtest.checks.size}")
                    Field("Mean miss", "${backtest.meanAbsoluteError.fmt()} days")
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

private val PredictionPolicy.label
    get() = when (this) {
        PredictionPolicy.AUTO -> "Auto"
        PredictionPolicy.PREFER_MODEL -> "Prefer model"
        PredictionPolicy.PREFER_MEAN -> "Prefer recent median"
    }

private val PredictionSource.label
    get() = when (this) {
        PredictionSource.MEASURED -> "Measured (temperature shift this cycle)"
        PredictionSource.LH_TEST -> "From your LH tests this cycle"
        PredictionSource.MODEL -> "On-device model"
        PredictionSource.USER_AVERAGE -> "Your own numbers (stated average or median)"
        PredictionSource.USER_ENTERED -> "Entered at setup"
        PredictionSource.LUTEAL_ESTIMATE -> "Cycle length minus 14 days"
    }
