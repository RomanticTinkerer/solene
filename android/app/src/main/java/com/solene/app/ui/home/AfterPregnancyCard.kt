package com.solene.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.data.pregnancy.AfterPregnancyInfo
import com.solene.app.ui.components.ArticleBottomSheet

/** Home card for the weeks after a pregnancy ends. The switch only shows after a birth. */
@Composable
fun AfterPregnancyCard(
    info: AfterPregnancyInfo,
    onBreastfeedingChange: (Boolean) -> Unit,
) {
    var showArticle by rememberSaveable { mutableStateOf(false) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            info.week?.let { week ->
                Text(
                    text = "After birth",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Week $week after birth",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            info.lines.forEach {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (info.week != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(value = info.breastfeeding, role = Role.Switch, onValueChange = onBreastfeedingChange),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Breastfeeding", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = info.breastfeeding, onCheckedChange = null)
                }
            }
            TextButton(onClick = { showArticle = true }) {
                Text(info.articleLabel)
            }
        }
    }
    if (showArticle) {
        val context = LocalContext.current
        val article = remember(context, info.articleId) { ArticleRepository(context).getById(info.articleId) }
        ArticleBottomSheet(article = article, onDismiss = { showArticle = false })
    }
}
