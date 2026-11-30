package com.solene.app.ui.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.solene.app.data.articles.Article
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.navigation.SoleneRoutes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Loads a single offline health article by route ID for [ArticleScreen].
 */
@HiltViewModel
class ArticleViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    articleRepository: ArticleRepository,
) : ViewModel() {
    private val articleId: String? = savedStateHandle.get<String>(SoleneRoutes.ARTICLE_ID_ARG)
    val article: Article? = articleId?.let(articleRepository::getById)
}
