package com.solene.app.ui.home

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solene.app.R
import com.solene.app.data.articles.ArticleRepository
import com.solene.app.data.pregnancy.AfterPregnancyInfo
import com.solene.app.ui.components.ArticleBottomSheet
import com.solene.app.ui.components.ExpressiveCard

/**
 * Home card for the weeks after a pregnancy ends. The switch and the way to the appointments only show after a birth:
 * after a loss, a leftover scan there would hurt.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AfterPregnancyCard(
    info: AfterPregnancyInfo,
    onBreastfeedingChange: (Boolean) -> Unit,
    onOpenAppointments: () -> Unit,
) {
    var showArticle by rememberSaveable { mutableStateOf(false) }
    ExpressiveCard(
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        icon = Icons.Outlined.ChildCare,
        iconShape = MaterialShapes.Flower.toShape(),
        overline = info.week?.let { stringResource(R.string.home_after_birth) },
        title = info.week?.let { stringResource(R.string.home_week_after_birth, it) },
    ) {
        info.lines.forEach {
            Text(text = com.solene.app.text.resText(it), style = MaterialTheme.typography.bodyMedium)
        }
        if (info.week != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(value = info.breastfeeding, role = Role.Switch, onValueChange = onBreastfeedingChange),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.home_breastfeeding), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = info.breastfeeding, onCheckedChange = null)
            }
        }
        if (info.week != null) {
            TextButton(
                onClick = onOpenAppointments,
                colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
            ) {
                Text(stringResource(R.string.home_after_birth_appointments), fontWeight = FontWeight.SemiBold)
            }
        }
        TextButton(
            onClick = { showArticle = true },
            colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
        ) {
            Text(androidx.compose.ui.res.stringResource(info.articleLabel), fontWeight = FontWeight.SemiBold)
        }
    }
    if (showArticle) {
        val context = LocalContext.current
        val article = remember(context, info.articleId) { ArticleRepository(context).getById(info.articleId) }
        ArticleBottomSheet(article = article, onDismiss = { showArticle = false })
    }
}
