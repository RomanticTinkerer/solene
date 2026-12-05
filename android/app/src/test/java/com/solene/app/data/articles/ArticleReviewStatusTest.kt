package com.solene.app.data.articles

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ArticleReviewStatusTest {

    private val reviewedOn = LocalDate.of(2025, 3, 1)

    private fun meta(by: String?, on: LocalDate?) = ArticleMeta(
        id = "x",
        title = "X",
        section = null,
        tags = emptyList(),
        sources = listOf("https://example.org"),
        license = "GPL-3.0-or-later",
        reviewedBy = by,
        reviewedOn = on,
    )

    @Test
    fun missingReviewerOrDateIsUnreviewed() {
        val today = reviewedOn.plusDays(10)
        assertEquals(ReviewStatus.UNREVIEWED, meta(null, null).reviewStatus(today))
        assertEquals(ReviewStatus.UNREVIEWED, meta(null, reviewedOn).reviewStatus(today))
        assertEquals(ReviewStatus.UNREVIEWED, meta(" ", reviewedOn).reviewStatus(today))
        assertEquals(ReviewStatus.UNREVIEWED, meta("Dr A", null).reviewStatus(today))
    }

    @Test
    fun reviewedThroughDay365ThenStaleOnDay366() {
        val article = meta("Dr A", reviewedOn)
        assertEquals(ReviewStatus.REVIEWED, article.reviewStatus(reviewedOn))
        assertEquals(ReviewStatus.REVIEWED, article.reviewStatus(reviewedOn.plusDays(365)))
        assertEquals(ReviewStatus.STALE, article.reviewStatus(reviewedOn.plusDays(366)))
    }
}
