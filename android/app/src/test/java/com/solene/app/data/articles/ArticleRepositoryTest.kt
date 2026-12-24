package com.solene.app.data.articles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ArticleRepositoryTest {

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
    fun groupsBundledArticlesByTopicAndOmitsEmptyTopics() {
        val grouped = bundledRepo().groupedByTopic()

        assertEquals(
            setOf("bleeding", "cervix", "how-solene-works", "mucus", "perimenopause", "see-a-doctor", "temperature", "tests", "trying-to-conceive"),
            grouped[ArticleTopic.CYCLE_AND_FERTILITY]?.map { it.id }?.toSet(),
        )
        assertEquals(
            setOf("desire", "exercise", "medication", "mood", "note", "pain", "sex", "symptoms", "tags"),
            grouped[ArticleTopic.SYMPTOMS]?.map { it.id }?.toSet(),
        )
        assertFalse(ArticleTopic.WELL_BEING in grouped)
        assertTrue(
            grouped[ArticleTopic.PREGNANCY].orEmpty().map { it.id }.containsAll(listOf("after-birth", "pregnancy-loss")),
        )
    }

    @Test
    fun skipsUnknownOptionalTagsGracefully() {
        val articles = mapOf(
            "pain-extra.md" to """
                ---
                id: pain-extra
                title: Pain with extra tag
                tags: [unknown_optional_tag, pain]
                sources:
                  - https://example.org/pain
                license: GPL-3.0-or-later
                ---
                Body.
            """.trimIndent(),
            "unknown-only.md" to """
                ---
                id: unknown-only
                title: Unknown topic
                tags: [unmapped_tag]
                sources:
                  - https://example.org/unknown
                license: CC-BY-4.0
                ---
                Body.
            """.trimIndent(),
        )
        val repo = ArticleRepository(
            listFiles = { articles.keys.toList() },
            openFile = { name -> articles.getValue(name).byteInputStream() },
        )

        val grouped = repo.groupedByTopic()

        assertEquals(listOf("pain-extra"), grouped[ArticleTopic.SYMPTOMS]?.map { it.id })
        assertEquals(1, grouped.size)
        assertEquals("pain-extra", repo.findByTags(listOf("pain", "unknown_optional_tag"))?.meta?.id)
        assertNull(repo.findByTags(listOf("completely_unknown_tag")))
    }
}
