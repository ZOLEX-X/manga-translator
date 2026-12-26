package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.zolexx.rawi.ui.HistoryIcon

private enum class Tab(val label: String, val icon: ImageVector) {
    LIBRARY("Library", Icons.Default.Home),
    UPDATES("Updates", Icons.Default.Notifications),
    HISTORY("History", HistoryIcon),
    BROWSE("Browse", Icons.Default.Search),
    SETTINGS("Settings", Icons.Default.Settings),
}

private var lastTab = 0

@Composable
fun HomeScreen() {
    var tab by rememberSaveable { mutableIntStateOf(lastTab) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = {
                            tab = i
                            lastTab = i
                        },
                        icon = { Icon(t.icon, null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(bottom = padding.calculateBottomPadding())) {
            when (Tab.entries[tab]) {
                Tab.LIBRARY -> LibraryScreen { tab = Tab.BROWSE.ordinal; lastTab = tab }
                Tab.UPDATES -> UpdatesScreen()
                Tab.HISTORY -> HistoryScreen()
                Tab.BROWSE -> BrowseScreen()
                Tab.SETTINGS -> SettingsScreen()
            }
        }
    }
}
