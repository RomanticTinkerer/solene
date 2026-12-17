package com.solene.app.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solene.app.data.insights.SymptomPattern

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SymptomPatternsCard(
    patterns: List<SymptomPattern>,
    modifier: Modifier = Modifier,
) {
    val patternBadges = listOf(
        MaterialShapes.Cookie4Sided.toShape() to Icons.Outlined.Spa,
        MaterialShapes.Sunny.toShape() to Icons.Outlined.WbSunny,
        MaterialShapes.Clover4Leaf.toShape() to Icons.Outlined.AutoAwesome,
        MaterialShapes.Heart.toShape() to Icons.Outlined.FavoriteBorder,
        MaterialShapes.Flower.toShape() to Icons.Outlined.Mood,
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatsShapeIcon(
                    icon = Icons.Outlined.AutoAwesome,
                    shape = MaterialShapes.Clover8Leaf.toShape(),
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                )
                Text(
                    text = stringResource(R.string.stats_patterns),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            if (patterns.isEmpty()) {
                Text(
                    text = stringResource(R.string.stats_patterns_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                )
            } else {
                patterns.forEachIndexed { index, pattern ->
                    val (shape, icon) = patternBadges[index % patternBadges.size]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        StatsShapeIcon(
                            icon = icon,
                            shape = shape,
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                            size = 34.dp,
                        )
                        Text(
                            text = com.solene.app.text.resText(pattern.text),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
