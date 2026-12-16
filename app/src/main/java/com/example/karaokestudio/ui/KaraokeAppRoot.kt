package com.example.karaokestudio.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.karaokestudio.R
import com.example.karaokestudio.ui.navigation.AppNavHost
import com.example.karaokestudio.ui.navigation.Screen
import com.example.karaokestudio.ui.navigation.navigateTab
import com.example.karaokestudio.ui.theme.Violet

private const val WIDE_DP = 600

private data class BottomItem(val screen: Screen, @StringRes val labelRes: Int, val icon: ImageVector)

private val bottomItems = listOf(
    BottomItem(Screen.Home, R.string.nav_home, Icons.Rounded.Home),
    BottomItem(Screen.Catalog, R.string.catalog_kataloh, Icons.Rounded.LibraryMusic),
    BottomItem(Screen.Favorites, R.string.favorites_obrane, Icons.Rounded.Favorite),
    BottomItem(Screen.History, R.string.nav_history, Icons.Rounded.History),
    BottomItem(Screen.Profile, R.string.nav_profile, Icons.Rounded.Person)
)

@Composable
fun KaraokeAppRoot() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = bottomItems.any { it.screen.route == currentRoute }

    val wide = LocalConfiguration.current.screenWidthDp >= WIDE_DP
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedTextColor = MaterialTheme.colorScheme.onSurface,
        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
    val railColors = NavigationRailItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedTextColor = MaterialTheme.colorScheme.onSurface,
        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar && !wide) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    bottomItems.forEach { item ->
                        NavigationBarItem(
                            selected = currentRoute == item.screen.route,
                            onClick = { navController.navigateTab(item.screen) },
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = { Text(stringResource(item.labelRes)) },
                            colors = itemColors
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)) {
            if (showBottomBar && wide) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                    bottomItems.forEach { item ->
                        NavigationRailItem(
                            selected = currentRoute == item.screen.route,
                            onClick = { navController.navigateTab(item.screen) },
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = { Text(stringResource(item.labelRes)) },
                            colors = railColors
                        )
                    }
                }
            }
            AppNavHost(navController = navController, modifier = Modifier.weight(1f))
        }
    }
}
