package com.solene.app.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.res.stringResource
import com.solene.app.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Bottom navigation bar — 5 tabs: Home, Calendar, Stats, You, Settings.
 */
data class BottomNavItem(
    val route: String,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

val bottomNavItems = listOf(
    BottomNavItem(
        route = "home",
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
    ),
    BottomNavItem(
        route = "calendar",
        labelRes = R.string.nav_calendar,
        selectedIcon = Icons.Filled.CalendarMonth,
        unselectedIcon = Icons.Outlined.CalendarMonth,
    ),
    BottomNavItem(
        route = "stats",
        labelRes = R.string.nav_stats,
        selectedIcon = Icons.Filled.QueryStats,
        unselectedIcon = Icons.Outlined.QueryStats,
    ),
    BottomNavItem(
        route = "you",
        labelRes = R.string.nav_you,
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.Person,
    ),
    BottomNavItem(
        route = "settings",
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
    ),
)

@Composable
fun SoleneBottomNav(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    items: List<BottomNavItem> = bottomNavItems,
) {
    BoxWithConstraints(modifier) {
        // The bar pads 8dp at both ends and puts 8dp between items.
        val itemWidth = (maxWidth - 16.dp - 8.dp * (items.size - 1)) / items.size
        val labelStyle = navLabelStyle(items, itemWidth - 4.dp)
        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            for (item in items) {
                val selected = currentRoute == item.route
                NavigationBarItem(
                    selected = selected,
                    onClick = { onNavigate(item.route) },
                    icon = { NavIcon(item, selected) },
                    label = { NavLabel(item, selected, labelStyle) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}

/** The same tabs down the left side, for a window too low for the bottom bar. */
@Composable
fun SoleneNavRail(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    items: List<BottomNavItem> = bottomNavItems,
) {
    val labelStyle = navLabelStyle(items, RailWidth - 8.dp)
    NavigationRail(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        // The screen around it is already padded for the system bars.
        windowInsets = WindowInsets(0),
    ) {
        for (item in items) {
            val selected = currentRoute == item.route
            NavigationRailItem(
                selected = selected,
                onClick = { onNavigate(item.route) },
                icon = { NavIcon(item, selected) },
                label = { NavLabel(item, selected, labelStyle) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

private val RailWidth = 80.dp

/**
 * One size for every tab label: as big as the text size setting asks, but no bigger than lets the
 * longest label fit in [width]. Measured bold, so the selected tab fits too.
 */
@Composable
private fun navLabelStyle(items: List<BottomNavItem>, width: Dp): TextStyle {
    val base = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold)
    val measurer = rememberTextMeasurer()
    val widthPx = with(LocalDensity.current) { width.toPx() }
    val labels = items.map { stringResource(it.labelRes) }
    return remember(labels, base, widthPx) {
        val widest = labels.maxOf { measurer.measure(it, base, maxLines = 1, softWrap = false).size.width }
        val ratio = if (widest > widthPx) widthPx / widest else 1f
        base.copy(fontSize = base.fontSize * ratio, lineHeight = base.lineHeight * ratio)
    }
}

@Composable
private fun NavIcon(item: BottomNavItem, selected: Boolean) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.15f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "navIconScale",
    )
    val label = stringResource(item.labelRes)
    // Filled when selected, outlined otherwise, with a quick crossfade between them.
    Crossfade(targetState = selected, label = "navIcon") { isSelected ->
        Icon(
            imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
            contentDescription = label,
            modifier = Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        )
    }
}

@Composable
private fun NavLabel(item: BottomNavItem, selected: Boolean, style: TextStyle) {
    Text(
        text = stringResource(item.labelRes),
        style = style,
        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}
