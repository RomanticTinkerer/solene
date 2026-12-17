package com.solene.app.ui.home

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.ui.components.ExpressiveCard
import com.solene.app.ui.components.ReadMoreLink

/** Compact card shown on Home when the user is near or inside their personal PMS window. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PmsWindowCard(
    message: com.solene.app.text.ResText,
    modifier: Modifier = Modifier,
) {
    ExpressiveCard(
        modifier = modifier.padding(top = 12.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = Icons.Outlined.Spa,
        iconShape = MaterialShapes.SoftBurst.toShape(),
        badgeColor = MaterialTheme.colorScheme.primary,
        onBadgeColor = MaterialTheme.colorScheme.onPrimary,
        overline = stringResource(R.string.home_pms_window),
    ) {
        Text(
            text = com.solene.app.text.resText(message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ReadMoreLink("symptoms")
    }
}
