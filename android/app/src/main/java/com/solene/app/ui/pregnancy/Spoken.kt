package com.solene.app.ui.pregnancy

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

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
internal fun Spoken.resolve(): String = when {
    plural != 0 -> pluralStringResource(plural, quantity, *args.toTypedArray())
    res == 0 -> ""
    args.isEmpty() -> stringResource(res)
    else -> stringResource(res, *args.toTypedArray())
}
