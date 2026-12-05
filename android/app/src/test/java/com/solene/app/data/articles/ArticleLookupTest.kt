package com.solene.app.data.articles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class ArticleLookupTest {

    private val assetsDir: File by lazy {
        listOf(
            File("src/main/assets/articles"),
            File("android/app/src/main/assets/articles"),
        ).firstOrNull(File::isDirectory)
            ?: error("Could not find src/main/assets/articles")
    }

    private fun bundledRepo(): ArticleRepository = ArticleRepository(
        listFiles = { assetsDir.list()?.toList().orEmpty() },
        openFile = { name -> File(assetsDir, name).inputStream() },
    )

    @Test
    fun resolvesAllDayLogSectionsById() {
        val repo = bundledRepo()
        val ids = listOf(
            "bleeding", "temperature", "mucus", "cervix", "mood", "pain", "medication",
            "desire", "exercise", "sex", "tests", "tags", "note",
        )

        for (id in ids) {
            val article = repo.getById(id)
            assertNotNull("Expected bundled article for id=$id", article)
            assertEquals(id, article!!.meta.id)
        }
    }

    @Test
    fun resolvesEveryWellbeingAndPregnancyLinkById() {
        val repo = bundledRepo()
        // Home cards (TTC, perimenopause, after birth, loss, evening check-in, PMS) and Stats cycle changes.
        val ids = listOf(
            "trying-to-conceive", "perimenopause", "after-birth", "pregnancy-loss",
            "exercise", "symptoms", "see-a-doctor",
        )

        for (id in ids) {
            assertEquals(id, repo.getById(id)?.meta?.id)
        }
    }

    @Test
    fun fallsBackToParentTagWhenSpecificArticleMissing() {
        val repo = bundledRepo()

        assertEquals("pain", repo.findByTags(listOf("pain", "cramps"))?.meta?.id)
        assertEquals("mood", repo.findByTags(listOf("mood", "tired"))?.meta?.id)
    }

    @Test
    fun prefersAllTagMatchOverParentFallback() {
        val articles = mapOf(
            "pain.md" to """
                ---
                id: pain
                title: Tracking pain
                section: pain
                tags: [pain]
                sources:
                  - https://example.org/pain
                license: GPL-3.0-or-later
                ---
                Overview.
            """.trimIndent(),
            "pain-cramps.md" to """
                ---
                id: pain-cramps
                title: Period cramps
                section: pain
                tags: [pain, cramps]
                sources:
                  - https://example.org/cramps
                license: GPL-3.0-or-later
                ---
                Cramps detail.
            """.trimIndent(),
        )
        val repo = ArticleRepository(
            listFiles = { articles.keys.toList() },
            openFile = { name -> articles.getValue(name).byteInputStream() },
        )

        assertEquals("pain-cramps", repo.findByTags(listOf("pain", "cramps"))?.meta?.id)
        assertEquals("pain", repo.findByTags(listOf("pain", "headache"))?.meta?.id)
    }

    @Test
    fun returnsNullWithoutThrowingForUnknownArticleOrMissingAsset() {
        val repo = bundledRepo()

        assertNull(repo.getById("non-existent"))
        assertNull(repo.findByTags(listOf("unknown-tag")))
        assertNull(repo.findByTags(emptyList()))
    }
}
