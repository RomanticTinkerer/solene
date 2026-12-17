package com.solene.app.ui.pregnancy

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.solene.app.text.ResText
import com.solene.app.text.resText

/** Screen text chosen outside composition. Empty when both ids are 0. */
data class Spoken(
    @StringRes val res: Int = 0,
    @PluralsRes val plural: Int = 0,
    val quantity: Int = 0,
    val args: List<Any> = emptyList(),
) {
    val isEmpty: Boolean get() = res == 0 && plural == 0
}

@Composable
internal fun Spoken.resolve(): String {
    val resolved = ArrayList<Any>(args.size)
    for (arg in args) {
        resolved += if (arg is ResText) resText(arg) else arg
    }
    val boxed = resolved.toTypedArray()
    return when {
        plural != 0 -> pluralStringResource(plural, quantity, *boxed)
        res == 0 -> ""
        boxed.isEmpty() -> stringResource(res)
        else -> stringResource(res, *boxed)
    }
}
