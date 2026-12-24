package com.solene.app.ui.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import com.solene.app.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.TemperatureUnit
import com.solene.app.domain.model.celsiusToFahrenheit
import com.solene.app.domain.model.formatTemperatureNumber
import com.solene.app.ui.log.label
import com.solene.app.ui.log.labelRes
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Quick filters for calendar search. Several filters match a day that has any of them. */
enum class CalendarSearchFilter(@StringRes val chipLabelRes: Int) {
    NOTES(R.string.calendar_filter_notes),
    BLEEDING(R.string.calendar_filter_bleeding),
    TEMPERATURE(R.string.calendar_filter_temperature),
    SYMPTOMS(R.string.calendar_filter_symptoms),
    PAIN(R.string.calendar_filter_pain),
    MOODS(R.string.calendar_filter_moods),
    TESTS(R.string.calendar_filter_tests),
}

/** English defaults keep the search unit tests free of Android resources. */
data class SearchWords(
    val ovulation: String = "Ovulation %1\$s",
    val pregnancy: String = "Pregnancy %1\$s",
    val logged: String = "Logged",
    val ellipsis: String = "...",
)

data class CalendarSearchHit(
    val day: CycleDay,
    val summary: String,
)

private const val SUMMARY_LIMIT = 96

/**
 * Logged days that match [query] and the selected [filters], newest first.
 * A blank query and no filters returns every day, still newest first.
 * With both a query and filters, a day has to match the text and at least one filter.
 */
fun searchCalendarDays(
    days: List<CycleDay>,
    query: String = "",
    filters: Set<CalendarSearchFilter> = emptySet(),
    temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    labelOf: (Enum<*>) -> String = { it.label() },
    words: SearchWords = SearchWords(),
): List<CalendarSearchHit> {
    val text = flatten(query)
    return days
        .filter { it.hasData() }
        .filter { day -> matchesFilters(day, filters) && matchesQuery(day, text, temperatureUnit, labelOf, words) }
        .sortedByDescending { it.date }
        .map { day -> CalendarSearchHit(day, summaryFor(day, text, temperatureUnit, labelOf, words)) }
}

private fun matchesFilters(day: CycleDay, filters: Set<CalendarSearchFilter>): Boolean {
    if (filters.isEmpty()) return true
    return filters.any { matchesFilter(day, it) }
}

private fun matchesFilter(day: CycleDay, filter: CalendarSearchFilter): Boolean = when (filter) {
    CalendarSearchFilter.NOTES -> !day.note.isNullOrBlank()
    CalendarSearchFilter.BLEEDING -> day.bleeding != null
    CalendarSearchFilter.TEMPERATURE -> day.temperature != null
    CalendarSearchFilter.SYMPTOMS -> day.symptoms.isNotEmpty() || day.pregnancySymptoms.isNotEmpty()
    CalendarSearchFilter.PAIN -> day.pain.isNotEmpty()
    CalendarSearchFilter.MOODS -> day.moods.isNotEmpty()
    CalendarSearchFilter.TESTS -> day.ovulationTest != null || day.pregnancyTest != null
}

private fun matchesQuery(
    day: CycleDay,
    query: String,
    unit: TemperatureUnit,
    labelOf: (Enum<*>) -> String,
    words: SearchWords,
): Boolean {
    if (query.isEmpty()) return true
    if (day.temperature != null && temperatureQueryMatches(day.temperature, query, unit)) return true
    return textLines(day, labelOf, words).any { it.contains(query, ignoreCase = true) }
}

private fun searchLines(
    day: CycleDay,
    unit: TemperatureUnit,
    labelOf: (Enum<*>) -> String,
    words: SearchWords,
): List<String> = buildList {
    addAll(textLines(day, labelOf, words))
    day.temperature?.let { add(temperatureLine(it, unit)) }
}

private fun textLines(
    day: CycleDay,
    labelOf: (Enum<*>) -> String,
    words: SearchWords,
): List<String> = buildList {
    day.note?.let { flatten(it).takeIf { it.isNotEmpty() } }?.let { add(it) }
    day.tags.map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
    day.symptoms.forEach { add(labelOf(it)) }
    day.pregnancySymptoms.forEach { add(labelOf(it)) }
    day.pain.forEach { add(labelOf(it)) }
    day.moods.forEach { add(labelOf(it)) }
    day.medication.forEach { add(labelOf(it)) }
    day.exercise.forEach { add(labelOf(it)) }
    day.bleeding?.let { add(labelOf(it)) }
    day.mucus?.let { add(labelOf(it)) }
    day.cervix?.let { cervix ->
        cervix.opening?.let { add(labelOf(it)) }
        cervix.firmness?.let { add(labelOf(it)) }
        cervix.position?.let { add(labelOf(it)) }
    }
    day.ovulationTest?.let { add(words.ovulation.format(labelOf(it).lowercase(Locale.ROOT))) }
    day.pregnancyTest?.let { add(words.pregnancy.format(labelOf(it).lowercase(Locale.ROOT))) }
}

private fun summaryFor(
    day: CycleDay,
    query: String,
    unit: TemperatureUnit,
    labelOf: (Enum<*>) -> String,
    words: SearchWords,
): String {
    val note = day.note?.let(::flatten).orEmpty()
    if (query.isNotEmpty() && note.contains(query, ignoreCase = true)) {
        return clip(noteExcerpt(note, query, words), words)
    }
    val lines = searchLines(day, unit, labelOf, words)
    val ordered = if (query.isEmpty()) {
        lines
    } else {
        val (hit, miss) = lines.partition { lineMatches(day, it, query, unit) }
        hit + miss
    }
    return clip(ordered.joinToString(", ").ifBlank { words.logged }, words)
}

private fun lineMatches(day: CycleDay, line: String, query: String, unit: TemperatureUnit): Boolean {
    val temp = day.temperature
    if (temp != null && line == temperatureLine(temp, unit)) {
        return temperatureQueryMatches(temp, query, unit)
    }
    return line.contains(query, ignoreCase = true)
}

private fun temperatureLine(celsius: Double, unit: TemperatureUnit) =
    "${formatTemperatureNumber(celsius, unit)}\u00A0${unit.symbol}"

/** "36.5" matches 36.50, and not 36.55. The match uses the temperature in [unit]. */
private fun temperatureQueryMatches(celsius: Double, query: String, unit: TemperatureUnit): Boolean {
    val q = query.lowercase(Locale.ROOT)
        .removeSuffix(unit.symbol.lowercase(Locale.ROOT))
        .removeSuffix("°c")
        .removeSuffix("°f")
        .trim()
        .replace(',', '.')
    if (q.isEmpty() || q.any { it != '.' && !it.isDigit() }) return false
    val display = when (unit) {
        TemperatureUnit.CELSIUS -> celsius
        TemperatureUnit.FAHRENHEIT -> celsiusToFahrenheit(celsius)
    }
    val two = String.format(Locale.US, "%.2f", display)
    val shown = formatTemperatureNumber(celsius, unit)
    return temperaturePrefix(shown, q) || temperaturePrefix(two, q)
}

private fun temperaturePrefix(text: String, query: String): Boolean {
    if (!text.startsWith(query)) return false
    return query.length == text.length || !text[query.length].isDigit()
}

private fun flatten(text: String): String = text.trim().replace(Regex("\\s+"), " ")

private fun noteExcerpt(note: String, query: String, words: SearchWords): String {
    val clean = note.replace('\n', ' ')
    if (clean.length <= SUMMARY_LIMIT) return clean
    val index = clean.indexOf(query, ignoreCase = true).coerceAtLeast(0)
    val start = (index - 24).coerceAtLeast(0)
    val end = (start + SUMMARY_LIMIT - 3).coerceAtMost(clean.length)
    val slice = clean.substring(start, end).trim()
    val prefix = if (start > 0) words.ellipsis else ""
    val suffix = if (end < clean.length) words.ellipsis else ""
    return prefix + slice + suffix
}

private fun clip(text: String, words: SearchWords): String {
    val clean = text.replace('\n', ' ').trim()
    if (clean.length <= SUMMARY_LIMIT) return clean
    return clean.take(SUMMARY_LIMIT - words.ellipsis.length).trimEnd() + words.ellipsis
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CalendarSearchSheet(
    days: List<CycleDay>,
    onDismiss: () -> Unit,
    onDayClick: (LocalDate) -> Unit,
    temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(emptySet<CalendarSearchFilter>()) }
    val resources = LocalContext.current.resources
    val words = SearchWords(
        ovulation = stringResource(R.string.calendar_search_ovulation),
        pregnancy = stringResource(R.string.calendar_search_pregnancy),
        logged = stringResource(R.string.calendar_search_logged),
        ellipsis = stringResource(R.string.calendar_search_ellipsis),
    )
    val hits = remember(days, query, selected, temperatureUnit, words) {
        searchCalendarDays(
            days,
            query,
            selected,
            temperatureUnit,
            labelOf = { resources.getString(it.labelRes()) },
            words = words,
        )
    }
    val browsing = query.isBlank() && selected.isEmpty()
    val focusManager = LocalFocusManager.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val listMax = searchListMax(maxHeight)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
            ) {
                Text(
                    text = stringResource(R.string.calendar_search_logs),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp),
                    placeholder = { Text(stringResource(R.string.calendar_search_placeholder)) },
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null)
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.calendar_search_clear))
                            }
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CalendarSearchFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = filter in selected,
                            onClick = {
                                selected = if (filter in selected) selected - filter else selected + filter
                            },
                            label = { Text(stringResource(filter.chipLabelRes)) },
                            shape = RoundedCornerShape(percent = 50),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                when {
                    hits.isEmpty() -> {
                        Text(
                            text = if (days.isEmpty()) {
                                stringResource(R.string.calendar_search_empty)
                            } else {
                                stringResource(R.string.calendar_search_no_match)
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                        )
                    }
                    else -> {
                        if (browsing) {
                            Text(
                                text = stringResource(R.string.calendar_search_recent),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = listMax),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(hits, key = { it.day.date.toEpochDay() }) { hit ->
                                SearchResultRow(
                                    hit = hit,
                                    onClick = { onDayClick(hit.day.date) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun searchListMax(maxHeight: Dp): Dp =
    if (maxHeight == Dp.Infinity) 420.dp else (maxHeight - 240.dp).coerceAtLeast(180.dp)

@Composable
private fun SearchResultRow(
    hit: CalendarSearchHit,
    onClick: () -> Unit,
) {
    val datePattern = stringResource(R.string.calendar_search_date)
    val dateText = remember(hit.day.date, datePattern) {
        hit.day.date.format(DateTimeFormatter.ofPattern(datePattern, Locale.getDefault()))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
        Text(
            text = dateText,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = hit.summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
