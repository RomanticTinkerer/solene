package com.solene.app.ui.library

import androidx.lifecycle.ViewModel
import com.solene.app.data.articles.ArticleMeta
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.data.articles.ArticleTopic
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Exposes bundled offline health articles grouped by topic for [LibraryScreen].
 */
@HiltViewModel
class LibraryViewModel @Inject constructor(
    articleRepository: ArticleRepository,
) : ViewModel() {
    val groups: Map<ArticleTopic, List<ArticleMeta>> = articleRepository.groupedByTopic()
}
