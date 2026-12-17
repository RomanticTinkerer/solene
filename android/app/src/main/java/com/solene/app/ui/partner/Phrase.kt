package com.solene.app.ui.partner

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

/** Screen text chosen outside composition. */
internal data class Phrase(
    @StringRes val res: Int = 0,
    @PluralsRes val plural: Int = 0,
    val quantity: Int = 0,
    val args: List<Any> = emptyList(),
)

@Composable
internal fun Phrase.resolve(): String = when {
    plural != 0 -> pluralStringResource(plural, quantity, *args.toTypedArray())
    args.isEmpty() -> stringResource(res)
    else -> stringResource(res, *args.toTypedArray())
}
