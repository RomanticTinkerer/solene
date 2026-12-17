package com.solene.app.text

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** A string or plural resource plus format args. Nested [ResText] args are resolved first. */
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
    val resolved = value.args.map { if (it is ResText) resolve(it) else it }.toTypedArray()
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

/** Shown when a field the user typed is rejected. The screen resolves [text]. */
class UserMessage(val text: ResText) : IllegalArgumentException()
