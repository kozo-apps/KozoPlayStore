package io.github.kozoapps.kozoplaystore.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.kozoapps.kozoplaystore.ui.screens.DailyScreen
import io.github.kozoapps.kozoplaystore.ui.screens.LabScreen
import io.github.kozoapps.kozoplaystore.ui.screens.SettingsScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KozoStoreRoot(
    uiState: StoreUiState,
    snackbarHostState: SnackbarHostState,
    viewModel: StoreViewModel,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (uiState.selectedTab) {
                            StoreTab.DAILY -> "Daily Apps"
                            StoreTab.LAB -> "Lab"
                            StoreTab.SETTINGS -> "Settings"
                        }
                    )
                },
                actions = {
                    if (uiState.selectedTab == StoreTab.DAILY && uiState.settings.hasUsername) {
                        IconButton(
                            onClick = { viewModel.refreshDaily() },
                            enabled = !uiState.isRefreshingDaily,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Refresh Daily apps",
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = uiState.selectedTab == StoreTab.DAILY,
                    onClick = { viewModel.selectTab(StoreTab.DAILY) },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (uiState.dailyUpdatesCount > 0) {
                                    Badge {
                                        Text(uiState.dailyUpdatesCount.toString())
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Filled.Apps, contentDescription = "Daily")
                        }
                    },
                    label = { Text("Daily") },
                )
                NavigationBarItem(
                    selected = uiState.selectedTab == StoreTab.LAB,
                    onClick = { viewModel.selectTab(StoreTab.LAB) },
                    icon = {
                        Icon(Icons.Filled.Science, contentDescription = "Lab")
                    },
                    label = { Text("Lab") },
                )
                NavigationBarItem(
                    selected = uiState.selectedTab == StoreTab.SETTINGS,
                    onClick = { viewModel.selectTab(StoreTab.SETTINGS) },
                    icon = {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    },
                    label = { Text("Settings") },
                )
            }
        },
    ) { innerPadding ->
        val screenModifier = Modifier.padding(innerPadding)
        when (uiState.selectedTab) {
            StoreTab.DAILY -> DailyScreen(
                uiState = uiState,
                onRefresh = viewModel::refreshDaily,
                onSaveFirstLaunchUsername = viewModel::saveUsernameAndRefresh,
                onInstallRelease = viewModel::installRelease,
                onOpenApp = viewModel::openInstalledApp,
                onUninstallConflict = viewModel::requestUninstall,
                onOpenUnknownSources = viewModel::openUnknownAppSourcesSettings,
                onDismissBanner = viewModel::dismissBanner,
                modifier = screenModifier,
            )

            StoreTab.LAB -> LabScreen(
                uiState = uiState,
                onScanLabClick = viewModel::scanLab,
                onInstallRelease = viewModel::installRelease,
                onOpenApp = viewModel::openInstalledApp,
                onUninstallConflict = viewModel::requestUninstall,
                onOpenUnknownSources = viewModel::openUnknownAppSourcesSettings,
                onDismissBanner = viewModel::dismissBanner,
                modifier = screenModifier,
            )

            StoreTab.SETTINGS -> SettingsScreen(
                uiState = uiState,
                onSaveUsername = viewModel::saveUsernameAndRefresh,
                onSaveSelfRepo = viewModel::saveSelfRepoOverride,
                onClearCache = viewModel::clearAllCaches,
                onOpenUnknownSources = viewModel::openUnknownAppSourcesSettings,
                modifier = screenModifier,
            )
        }
    }
}
