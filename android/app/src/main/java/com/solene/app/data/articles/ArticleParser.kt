package com.solene.app.data.articles

import java.io.BufferedReader
import java.io.StringReader
import java.time.LocalDate

/** Parses `---` front matter and plain Markdown bodies without external YAML/Markdown libs. */
object ArticleParser {

    fun parseMeta(raw: String): ArticleMeta =
        BufferedReader(StringReader(raw)).use(::parseMeta)

    fun parseMeta(reader: BufferedReader): ArticleMeta {
        val first = reader.readLine()?.trim()
        require(first == "---") { "Article must start with --- front matter" }

        val scalars = mutableMapOf<String, String?>()
        val lists = mutableMapOf<String, MutableList<String>>()
        var currentListKey: String? = null
        var closed = false

        while (true) {
            val line = reader.readLine() ?: break
            val trimmed = line.trim()
            if (trimmed == "---") {
                closed = true
                break
            }
            if (trimmed.isEmpty()) continue

            if (trimmed.startsWith("- ")) {
                val key = currentListKey
                    ?: throw IllegalArgumentException("Unexpected list item without key: $line")
                lists.getOrPut(key) { mutableListOf() }.add(unquote(trimmed.removePrefix("- ").trim()))
                continue
            }

            val colon = trimmed.indexOf(':')
            require(colon > 0) { "Invalid front matter line: $line" }
            val key = trimmed.substring(0, colon).trim()
            val value = trimmed.substring(colon + 1).trim()
            currentListKey = null

            when {
                value.isEmpty() -> {
                    lists.getOrPut(key) { mutableListOf() }
                    currentListKey = key
                }
                value.startsWith("[") && value.endsWith("]") -> {
                    val items = value.substring(1, value.length - 1)
                        .split(',')
                        .map { unquote(it.trim()) }
                        .filter { it.isNotEmpty() }
                    lists[key] = items.toMutableList()
                }
                else -> scalars[key] = unquote(value).takeUnless { it == "null" || it == "~" }
            }
        }

        require(closed) { "Article front matter missing closing ---" }

        val id = scalars["id"]?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Article missing required id")
        val title = scalars["title"]?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Article missing required title")
        val license = scalars["license"]?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Article missing required license")

        return ArticleMeta(
            id = id,
            title = title,
            section = scalars["section"]?.takeIf { it.isNotBlank() },
            tags = lists["tags"].orEmpty(),
            sources = lists["sources"].orEmpty(),
            license = license,
            reviewedBy = scalars["reviewed_by"]?.takeIf { it.isNotBlank() },
            reviewedOn = scalars["reviewed_on"]?.takeIf { it.isNotBlank() }?.let(LocalDate::parse),
        )
    }

    fun parse(raw: String): Article =
        BufferedReader(StringReader(raw)).use { reader ->
            val meta = parseMeta(reader)
            val body = reader.readText().trim()
            Article(meta = meta, bodyMarkdown = body)
        }

    private fun unquote(value: String): String {
        if (value.length >= 2) {
            val first = value.first()
            val last = value.last()
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length - 1)
            }
        }
        return value
    }
}
