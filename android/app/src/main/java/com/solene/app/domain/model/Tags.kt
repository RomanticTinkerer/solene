package com.solene.app.domain.model

import java.util.Locale

const val MAX_TAG_LENGTH = 30

/**
 * Tidies a typed tag: drops `;` (the export separator), trims, collapses spaces
 * and caps it at [MAX_TAG_LENGTH]. Returns the spelling from [known] when one
 * matches ignoring case, and null for blank input.
 */
fun normalizeTag(text: String, known: Collection<String> = emptyList()): String? {
    val tag = text.replace(';', ' ').trim().replace(Regex("\\s+"), " ")
        .takeMaxTagLength().trimEnd().ifEmpty { return null }
    return known.firstOrNull { it.equals(tag, ignoreCase = true) } ?: tag
}

/** Truncates to [MAX_TAG_LENGTH] UTF-16 code units without splitting a trailing surrogate pair. */
internal fun String.takeMaxTagLength(): String =
    take(MAX_TAG_LENGTH).let { if (it.isNotEmpty() && it.last().isHighSurrogate()) it.dropLast(1) else it }

/** Each tag once (ignoring case, first spelling wins), sorted alphabetically ignoring case. */
fun distinctSortedTags(tags: Iterable<String>): List<String> =
    tags.distinctBy { it.lowercase(Locale.ROOT) }.sortedWith(String.CASE_INSENSITIVE_ORDER)
