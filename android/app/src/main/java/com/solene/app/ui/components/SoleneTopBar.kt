package com.solene.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

/**
 * Shared top app bar for Solene. A medium bar with a big title that sits on the
 * screen background and collapses to a small one as the content scrolls.
 * Pass an exitUntilCollapsed scroll behavior to get the collapse.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoleneTopBar(
    title: String,
    modifier: Modifier = Modifier,
    showBack: Boolean = false,
    onBackClick: () -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null,
    // A low window, like a phone on its side, gets the small bar so the screen keeps its room.
    compact: Boolean = false,
) {
    // The scroll behavior is shared by every screen, so open each new screen expanded.
    LaunchedEffect(title) {
        scrollBehavior?.state?.let {
            it.heightOffset = 0f
            it.contentOffset = 0f
        }
    }
    val titleText: @Composable () -> Unit = {
        Text(
            text = title,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val navigationIcon: @Composable () -> Unit = {
        if (showBack) {
            IconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.nav_back),
                )
            }
        }
    }
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
    )
    if (compact) {
        TopAppBar(title = titleText, navigationIcon = navigationIcon, colors = colors, scrollBehavior = scrollBehavior, modifier = modifier)
    } else {
        MediumTopAppBar(title = titleText, navigationIcon = navigationIcon, colors = colors, scrollBehavior = scrollBehavior, modifier = modifier)
    }
}
