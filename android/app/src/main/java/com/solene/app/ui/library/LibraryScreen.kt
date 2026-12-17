package com.solene.app.ui.library

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.solene.app.data.articles.ArticleTopic

/**
 * Browsable offline health article library grouped by topic.
 */
@Composable
fun LibraryScreen(
    onArticleClick: (String) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val groups = viewModel.groups
    if (groups.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.library_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedTopic by rememberSaveable { mutableStateOf<ArticleTopic?>(null) }

    val trimmedQuery = searchQuery.trim()
    val filteredGroups = groups.entries.mapNotNull { (topic, articles) ->
        if (selectedTopic != null && selectedTopic != topic) return@mapNotNull null
        val matchingArticles = if (trimmedQuery.isEmpty()) {
            articles
        } else {
            articles.filter { meta ->
                meta.title.contains(trimmedQuery, ignoreCase = true) ||
                    topic.title.contains(trimmedQuery, ignoreCase = true) ||
                    meta.tags.any { it.contains(trimmedQuery, ignoreCase = true) }
            }
        }
        if (matchingArticles.isEmpty()) null else topic to matchingArticles
    }

    val topicRows = groups.entries.toList().chunked(2)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = 0.6f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "search_pill") {
            LibrarySearchPill(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
            )
        }

        item(key = "topics_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.library_topics),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (selectedTopic != null) {
                    FilledTonalButton(
                        onClick = { selectedTopic = null },
                        shape = RoundedCornerShape(percent = 50),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.library_all_topics))
                    }
                }
            }
        }

        items(
            items = topicRows,
            key = { row -> row.joinToString("_") { it.key.name } },
        ) { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                row.forEach { (topic, articles) ->
                    TopicTile(
                        topic = topic,
                        articleCount = articles.size,
                        selected = selectedTopic == topic,
                        onClick = {
                            selectedTopic = if (selectedTopic == topic) null else topic
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        if (filteredGroups.isEmpty()) {
            item(key = "empty_results") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.library_no_match),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        FilledTonalButton(
                            onClick = {
                                searchQuery = ""
                                selectedTopic = null
                            },
                            shape = RoundedCornerShape(percent = 50),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.library_clear_filters))
                        }
                    }
                }
            }
        } else {
            filteredGroups.forEach { (topic, articles) ->
                item(key = "header_${topic.name}") {
                    val headerColor = when (topic) {
                        ArticleTopic.CYCLE_AND_FERTILITY -> MaterialTheme.colorScheme.primary
                        ArticleTopic.SYMPTOMS -> MaterialTheme.colorScheme.secondary
                        ArticleTopic.WELL_BEING -> MaterialTheme.colorScheme.tertiary
                        ArticleTopic.PREGNANCY -> MaterialTheme.colorScheme.primary
                    }
                    Text(
                        text = topic.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = headerColor,
                        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                    )
                }
                items(
                    items = articles,
                    key = { meta -> "${topic.name}_${meta.id}" },
                ) { meta ->
                    ArticleRowCard(
                        meta = meta,
                        topic = topic,
                        onClick = { onArticleClick(meta.id) },
                    )
                }
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
