package com.solene.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.solene.app.R
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.solene.app.data.articles.Article
import com.solene.app.data.articles.ArticleMeta
import com.solene.app.data.articles.ReviewStatus
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The app's injected clock, provided by MainActivity so article review dates follow the simulated today. */
val LocalClock = staticCompositionLocalOf<Clock> { Clock.systemDefaultZone() }

/**
 * Shared article view body rendering title, plain-Markdown content,
 * disclaimer, sources, and licence attribution.
 */
@Composable
fun ArticleContent(
    article: Article?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (article == null) {
            Text(
                text = stringResource(R.string.components_article_unavailable),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.components_article_unavailable_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }

        Text(
            text = article.meta.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )

        ReviewBanner(article.meta, LocalDate.now(LocalClock.current))

        MarkdownBody(article.bodyMarkdown)

        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

        if (article.meta.sources.isNotEmpty()) {
            Text(
                text = stringResource(R.string.components_sources, article.meta.sources.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val licenceLine = if (article.meta.sources.any { it.contains("bloodyhealth/drip") }) {
            stringResource(R.string.components_licence_drip, article.meta.license)
        } else {
            stringResource(R.string.components_licence, article.meta.license)
        }
        Text(
            text = licenceLine,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun ReviewBanner(meta: ArticleMeta, today: LocalDate) {
    val status = meta.reviewStatus(today)
    val reviewed = meta.reviewedOn?.format(DateTimeFormatter.ofPattern(stringResource(R.string.components_date_month_day_year)))
    val text = when (status) {
        ReviewStatus.UNREVIEWED -> stringResource(R.string.components_review_none)
        ReviewStatus.REVIEWED -> stringResource(R.string.components_review_done, meta.reviewedBy.orEmpty(), reviewed.orEmpty())
        ReviewStatus.STALE -> stringResource(R.string.components_review_stale, meta.reviewedBy.orEmpty(), reviewed.orEmpty())
    } + stringResource(R.string.components_review_disclaimer)
    val reviewedNow = status == ReviewStatus.REVIEWED
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (reviewedNow) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = if (reviewedNow) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(text = text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private sealed interface MarkdownBlock {
    data class Heading(val text: String, val level: Int) : MarkdownBlock
    data class Bullet(val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
}

@Composable
private fun MarkdownBody(markdown: String) {
    for (block in parseBlocks(markdown)) {
        when (block) {
            is MarkdownBlock.Heading -> Text(
                text = inlineBold(block.text),
                style = if (block.level == 1) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp),
            )
            is MarkdownBlock.Bullet -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "•",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = inlineBold(block.text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            is MarkdownBlock.Paragraph -> Text(
                text = inlineBold(block.text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

private fun parseBlocks(markdown: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val paragraph = StringBuilder()

    fun flush() {
        val text = paragraph.toString().trim()
        if (text.isNotEmpty()) blocks.add(MarkdownBlock.Paragraph(text))
        paragraph.clear()
    }

    for (rawLine in markdown.lines()) {
        val line = rawLine.trim()
        when {
            line.isEmpty() -> flush()
            line.startsWith("## ") -> {
                flush()
                blocks.add(MarkdownBlock.Heading(line.removePrefix("## "), level = 2))
            }
            line.startsWith("# ") -> {
                flush()
                blocks.add(MarkdownBlock.Heading(line.removePrefix("# "), level = 1))
            }
            line.startsWith("- ") -> {
                flush()
                blocks.add(MarkdownBlock.Bullet(line.removePrefix("- ")))
            }
            else -> {
                if (paragraph.isNotEmpty()) paragraph.append(' ')
                paragraph.append(line)
            }
        }
    }
    flush()
    return blocks
}

private fun inlineBold(text: String): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    while (cursor < text.length) {
        val start = text.indexOf("**", cursor)
        if (start < 0) {
            append(text.substring(cursor))
            break
        }
        val end = text.indexOf("**", start + 2)
        if (end < 0) {
            append(text.substring(cursor))
            break
        }
        append(text.substring(cursor, start))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
            append(text.substring(start + 2, end))
        }
        cursor = end + 2
    }
}
