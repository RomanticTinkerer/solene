package com.solene.app.ui.partner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VolunteerActivism
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.partner.PartnerTip
import com.solene.app.ui.components.ExpressiveCard

/** "How you can help" for the partner, one connected row per tip. Text wraps, never clips. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PartnerTipsCard(tips: List<PartnerTip>, modifier: Modifier = Modifier) {
    ExpressiveCard(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        icon = Icons.Outlined.VolunteerActivism,
        iconShape = MaterialShapes.Heart.toShape(),
        title = stringResource(R.string.partner_how_you_can_help),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            tips.forEachIndexed { i, tip ->
                val top = if (i == 0) 20.dp else 6.dp
                val bottom = if (i == tips.lastIndex) 20.dp else 6.dp
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RoundedCornerShape(top, top, bottom, bottom),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(com.solene.app.text.resText(tip.title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            com.solene.app.text.resText(tip.body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
