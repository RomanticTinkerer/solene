package com.solene.app.data.articles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class ArticleParserTest {

    @Test
    fun parsesValidFrontMatterAndMarkdownBody() {
        val raw = """
            ---
            id: pain-cramps
            title: Period cramps
            section: pain
            tags: [pain, cramps, menstrual]
            sources:
              - https://example.org/source-one
              - https://example.org/source-two
            license: CC-BY-4.0
            reviewed_by: Dr. Example
            reviewed_on: 2026-10-15
            ---

            ## Overview

            Short paragraph with **bold text**.

            - First point
            - Second point
        """.trimIndent()

        val article = ArticleParser.parse(raw)

        assertEquals("pain-cramps", article.meta.id)
        assertEquals("Period cramps", article.meta.title)
        assertEquals("pain", article.meta.section)
        assertEquals(listOf("pain", "cramps", "menstrual"), article.meta.tags)
        assertEquals(
            listOf("https://example.org/source-one", "https://example.org/source-two"),
            article.meta.sources,
        )
        assertEquals("CC-BY-4.0", article.meta.license)
        assertEquals("Dr. Example", article.meta.reviewedBy)
        assertEquals(LocalDate.of(2026, 10, 15), article.meta.reviewedOn)
        assertTrue(article.bodyMarkdown.startsWith("## Overview"))
        assertTrue(article.bodyMarkdown.contains("- Second point"))
    }

    @Test
    fun parsesNullReviewFields() {
        val raw = """
            ---
            id: sample
            title: Sample title
            tags: [sample]
            sources:
              - https://example.org/source
            license: GPL-3.0-or-later
            reviewed_by: null
            reviewed_on: null
            ---

            Body text.
        """.trimIndent()

        val meta = ArticleParser.parseMeta(raw)

        assertNull(meta.section)
        assertNull(meta.reviewedBy)
        assertNull(meta.reviewedOn)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMissingClosingDelimiter() {
        ArticleParser.parse(
            """
            ---
            id: broken
            title: Broken
            license: GPL-3.0-or-later
            """.trimIndent(),
        )
    }

    @Test
    fun allBundledArticlesAreValidAndCompatible() {
        val dir = listOf(
            File("src/main/assets/articles"),
            File("android/app/src/main/assets/articles"),
        ).firstOrNull(File::isDirectory)
            ?: error("Could not find src/main/assets/articles")

        val files = dir.listFiles { _, name -> name.endsWith(".md") }?.sortedBy { it.name }.orEmpty()
        assertTrue("Expected bundled articles in $dir", files.isNotEmpty())

        for (file in files) {
            val article = ArticleParser.parse(file.readText())
            assertTrue("${file.name}: id is blank", article.meta.id.isNotBlank())
            assertTrue("${file.name}: title is blank", article.meta.title.isNotBlank())
            assertTrue("${file.name}: sources is empty", article.meta.sources.isNotEmpty())
            assertFalse(
                "${file.name}: disallowed -NC license ${article.meta.license}",
                article.meta.license.contains("-NC", ignoreCase = true),
            )
            assertTrue("${file.name}: body is blank", article.bodyMarkdown.isNotBlank())
        }
    }
}
