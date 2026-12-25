package com.solene.app.text

import android.content.Context
import android.text.format.DateFormat
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A string or plural resource plus format args. Nested [ResText] args are resolved first, a [LocalDate] becomes "Jan 13". */
data class ResText(
    @StringRes val id: Int,
    val args: List<Any> = emptyList(),
    /** Set when [id] is a plurals resource. */
    val quantity: Int? = null,
)

fun text(@StringRes id: Int, vararg args: Any): ResText = ResText(id, args.toList())

fun plural(@PluralsRes id: Int, quantity: Int, vararg args: Any): ResText =
    ResText(id, args.toList(), quantity)

fun Context.resolve(value: ResText): String {
    val resolved = value.args.map {
        when (it) {
            is ResText -> resolve(it)
            is LocalDate -> it.monthDay()
            else -> it
        }
    }.toTypedArray()
    return if (value.quantity != null) {
        if (resolved.isEmpty()) resources.getQuantityString(value.id, value.quantity)
        else resources.getQuantityString(value.id, value.quantity, *resolved)
    } else if (resolved.isEmpty()) {
        getString(value.id)
    } else {
        getString(value.id, *resolved)
    }
}

@Composable
fun resText(value: ResText): String = LocalContext.current.resolve(value)

/** "Jan 13", or "13 Jan" where people write it that way. The space doesn't break, so the line can't split the date. */
fun LocalDate.monthDay(locale: Locale = Locale.getDefault()): String =
    format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMd"), locale)).replace(' ', '\u00A0')

/** Shown when a field the user typed is rejected. The screen resolves [text]. */
class UserMessage(val text: ResText) : IllegalArgumentException()
