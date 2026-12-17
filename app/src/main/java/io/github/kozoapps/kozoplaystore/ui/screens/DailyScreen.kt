package io.github.kozoapps.kozoplaystore.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.kozoapps.kozoplaystore.BuildConfig
import io.github.kozoapps.kozoplaystore.data.model.CachedAppRelease
import io.github.kozoapps.kozoplaystore.ui.InstallTaskState
import io.github.kozoapps.kozoplaystore.ui.StoreUiState
import io.github.kozoapps.kozoplaystore.ui.components.AppReleaseCard
import io.github.kozoapps.kozoplaystore.ui.components.FirstLaunchSetupCard
import io.github.kozoapps.kozoplaystore.ui.components.RateLimitBanner
import io.github.kozoapps.kozoplaystore.ui.components.SelfUpdateBanner
import io.github.kozoapps.kozoplaystore.ui.components.UiFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyScreen(
    uiState: StoreUiState,
    onRefresh: () -> Unit,
    onSaveFirstLaunchUsername: (String) -> Unit,
    onInstallRelease: (CachedAppRelease, String?) -> Unit,
    onOpenApp: (String) -> Unit,
    onUninstallConflict: (String) -> Unit,
    onOpenUnknownSources: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (uiState.settingsLoaded && !uiState.settings.hasUsername) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(16.dp),
        ) {
            FirstLaunchSetupCard(onSaveUsername = onSaveFirstLaunchUsername)
        }
        return
    }

    PullToRefreshBox(
        isRefreshing = uiState.isRefreshingDaily,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val selfUpdate = uiState.selfUpdate
            if (selfUpdate != null && selfUpdate.isUpdateAvailable) {
                item(key = "self_update_banner") {
                    SelfUpdateBanner(
                        selfUpdate = selfUpdate,
                        installState = uiState.installStates[selfUpdate.release.repoFullName]
                            ?: InstallTaskState.Idle,
                        onInstallClick = {
                            onInstallRelease(selfUpdate.release, BuildConfig.APPLICATION_ID)
                        },
                        onUninstallConflictClick = onUninstallConflict,
                        onOpenUnknownSources = onOpenUnknownSources,
                    )
                }
            }

            item(key = "rate_limit_banner") {
                RateLimitBanner(
                    message = uiState.bannerMessage,
                    rateLimit = uiState.rateLimit,
                    isRateLimited = uiState.isRateLimited,
                    onDismiss = onDismissBanner,
                )
            }

            if (uiState.lastDailySyncEpochMillis > 0L) {
                item(key = "sync_meta") {
                    Text(
                        text = "Account: ${uiState.settings.githubUsername} • " +
                            "Last refreshed ${UiFormatters.formatEpochMillis(uiState.lastDailySyncEpochMillis)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (uiState.dailyApps.isEmpty() && !uiState.isRefreshingDaily) {
                item(key = "empty_daily") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "No Daily APK releases found",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Add the \"daily-apk\" GitHub topic to public repositories under " +
                                    "\"${uiState.settings.githubUsername}\" and publish a release with an .apk asset " +
                                    "(and CI-generated meta.json). Pull down to refresh.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(
                    items = uiState.dailyApps,
                    key = { it.repoFullName },
                ) { entry ->
                    AppReleaseCard(
                        entry = entry,
                        installState = uiState.installStates[entry.repoFullName] ?: InstallTaskState.Idle,
                        onInstallOrUpdateClick = {
                            onInstallRelease(entry.release, entry.resolvedPackageName)
                        },
                        onOpenClick = onOpenApp,
                        onUninstallConflictClick = onUninstallConflict,
                        onOpenUnknownSources = onOpenUnknownSources,
                    )
                }
            }
        }
    }
}
