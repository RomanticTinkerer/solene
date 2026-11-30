package com.solene.app.data.articles

import android.content.Context
import java.io.InputStream

/** Reads bundled Markdown health articles from `assets/articles/`, indexing only front matter at first. */
class ArticleRepository internal constructor(
    private val listFiles: () -> List<String>,
    private val openFile: (String) -> InputStream,
) {
    constructor(context: Context) : this(
        listFiles = { context.assets.list(ARTICLES_DIR)?.toList().orEmpty() },
        openFile = { name -> context.assets.open("$ARTICLES_DIR/$name") },
    )

    private data class Entry(val fileName: String, val meta: ArticleMeta)

    private val entries: List<Entry> by lazy {
        runCatching { listFiles() }.getOrDefault(emptyList())
            .filter { it.endsWith(".md") }
            .sorted()
            .mapNotNull { fileName ->
                runCatching {
                    openFile(fileName).bufferedReader().use { reader ->
                        Entry(fileName, ArticleParser.parseMeta(reader))
                    }
                }.getOrNull()
            }
    }

    fun getById(id: String): Article? {
        val entry = entries.firstOrNull { it.meta.id == id } ?: return null
        return loadBody(entry)
    }

    /**
     * Finds the article matching all [tags]; if none matches all, falls back to the
     * first matching tag in order so granular symptom links reach their parent guide.
     */
    fun findByTags(tags: List<String>): Article? {
        val normalized = tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (normalized.isEmpty()) return null

        val allMatch = entries.firstOrNull { entry ->
            val entryTags = entry.meta.tags.map { it.lowercase() }.toSet()
            normalized.all { it in entryTags }
        }
        if (allMatch != null) return loadBody(allMatch)

        for (tag in normalized) {
            val fallback = entries.firstOrNull { it.meta.id.lowercase() == tag }
                ?: entries.firstOrNull { entry ->
                    entry.meta.section?.lowercase() == tag ||
                        entry.meta.tags.any { it.lowercase() == tag }
                }
            if (fallback != null) return loadBody(fallback)
        }
        return null
    }

    private fun loadBody(entry: Entry): Article? =
        runCatching {
            openFile(entry.fileName).bufferedReader().use { reader ->
                ArticleParser.parse(reader.readText())
            }
        }.getOrNull()

    private companion object {
        const val ARTICLES_DIR = "articles"
    }
}
