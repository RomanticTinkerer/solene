package com.solene.app.ui.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.solene.app.ui.components.ArticleContent

/**
 * Full-screen reader for a bundled offline health article.
 */
@Composable
fun ArticleScreen(
    viewModel: ArticleViewModel = hiltViewModel(),
) {
    ArticleContent(
        article = viewModel.article,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
    )
}
