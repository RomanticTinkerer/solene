package com.solene.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.data.insights.PerimenopauseSummary
import com.solene.app.ui.components.ArticleBottomSheet

/** Home card for perimenopause mode, with a link to the article. */
@Composable
fun PerimenopauseCard(summary: PerimenopauseSummary) {
    var showArticle by rememberSaveable { mutableStateOf(false) }
    Card(
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Perimenopause",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            summary.lines().forEach {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { showArticle = true }) {
                Text("Perimenopause: what to expect")
            }
        }
    }
    if (showArticle) {
        val context = LocalContext.current
        val article = remember(context) { ArticleRepository(context).getById("perimenopause") }
        ArticleBottomSheet(article = article, onDismiss = { showArticle = false })
    }
}
