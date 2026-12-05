package com.solene.app.data.articles

import java.time.LocalDate

enum class ArticleTopic(val title: String) {
    CYCLE_AND_FERTILITY("Cycle & Fertility"),
    SYMPTOMS("Symptoms"),
    WELL_BEING("Well-being"),
    PREGNANCY("Pregnancy"),
}

enum class ReviewStatus { UNREVIEWED, REVIEWED, STALE }

data class ArticleMeta(
    val id: String,
    val title: String,
    val section: String?,
    val tags: List<String>,
    val sources: List<String>,
    val license: String,
    val reviewedBy: String?,
    val reviewedOn: LocalDate?,
) {
    /** A review counts for 365 days; from day 366 the article is due for a yearly review. */
    fun reviewStatus(today: LocalDate): ReviewStatus = when {
        reviewedBy.isNullOrBlank() || reviewedOn == null -> ReviewStatus.UNREVIEWED
        reviewedOn.plusDays(365).isBefore(today) -> ReviewStatus.STALE
        else -> ReviewStatus.REVIEWED
    }
}

data class Article(
    val meta: ArticleMeta,
    val bodyMarkdown: String,
)
