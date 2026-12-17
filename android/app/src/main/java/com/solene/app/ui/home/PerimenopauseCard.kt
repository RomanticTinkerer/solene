package com.solene.app.ui.home

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.data.insights.PerimenopauseSummary
import com.solene.app.ui.components.ArticleBottomSheet
import com.solene.app.ui.components.ExpressiveCard

/** Home card for perimenopause mode, with a link to the article. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PerimenopauseCard(summary: PerimenopauseSummary) {
    var showArticle by rememberSaveable { mutableStateOf(false) }
    ExpressiveCard(
        modifier = Modifier.padding(top = 12.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        icon = Icons.Outlined.WbTwilight,
        iconShape = MaterialShapes.Clover8Leaf.toShape(),
        badgeColor = MaterialTheme.colorScheme.tertiary,
        onBadgeColor = MaterialTheme.colorScheme.onTertiary,
        title = stringResource(R.string.home_perimenopause),
    ) {
        summary.lines().forEach {
            Text(
                text = com.solene.app.text.resText(it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = { showArticle = true }) {
            Text(stringResource(R.string.home_perimenopause_article), fontWeight = FontWeight.SemiBold)
        }
    }
    if (showArticle) {
        val context = LocalContext.current
        val article = remember(context) { ArticleRepository(context).getById("perimenopause") }
        ArticleBottomSheet(article = article, onDismiss = { showArticle = false })
    }
}
