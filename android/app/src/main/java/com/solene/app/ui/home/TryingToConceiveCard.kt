package com.solene.app.ui.home

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChildFriendly
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.ui.components.ArticleBottomSheet
import com.solene.app.ui.components.ExpressiveCard

/** Home card for the "Trying to conceive" tracking goal. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TryingToConceiveCard(lines: List<com.solene.app.text.ResText>) {
    var showArticle by rememberSaveable { mutableStateOf(false) }
    ExpressiveCard(
        modifier = Modifier.padding(top = 12.dp),
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        icon = Icons.Outlined.ChildFriendly,
        iconShape = MaterialShapes.Heart.toShape(),
        title = stringResource(R.string.home_trying_title),
    ) {
        lines.forEach {
            Text(text = com.solene.app.text.resText(it), style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(
            onClick = { showArticle = true },
            colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
        ) {
            Text(stringResource(R.string.home_trying_article), fontWeight = FontWeight.SemiBold)
        }
    }
    if (showArticle) {
        val context = LocalContext.current
        val article = remember(context) { ArticleRepository(context).getById("trying-to-conceive") }
        ArticleBottomSheet(article = article, onDismiss = { showArticle = false })
    }
}
