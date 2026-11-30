package com.solene.app.data.articles

import java.time.LocalDate

data class ArticleMeta(
    val id: String,
    val title: String,
    val section: String?,
    val tags: List<String>,
    val sources: List<String>,
    val license: String,
    val reviewedBy: String?,
    val reviewedOn: LocalDate?,
)

data class Article(
    val meta: ArticleMeta,
    val bodyMarkdown: String,
)
