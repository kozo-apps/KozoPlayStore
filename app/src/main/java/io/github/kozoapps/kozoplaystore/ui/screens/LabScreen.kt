package io.github.kozoapps.kozoplaystore.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.kozoapps.kozoplaystore.data.model.CachedAppRelease
import io.github.kozoapps.kozoplaystore.ui.InstallTaskState
import io.github.kozoapps.kozoplaystore.ui.StoreUiState
import io.github.kozoapps.kozoplaystore.ui.components.AppReleaseCard
import io.github.kozoapps.kozoplaystore.ui.components.RateLimitBanner
import io.github.kozoapps.kozoplaystore.ui.components.UiFormatters

@Composable
fun LabScreen(
    uiState: StoreUiState,
    onScanLabClick: () -> Unit,
    onInstallRelease: (CachedAppRelease, String?) -> Unit,
    onOpenApp: (String) -> Unit,
    onUninstallConflict: (String) -> Unit,
    onOpenUnknownSources: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "lab_header") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Science,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Lab Experiments",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = "Public repositories without the \"daily-apk\" topic are never auto-queried on launch to preserve GitHub's 60 req/hr unauthenticated IP quota. Tap Scan Lab to check ${uiState.labRepos.size} repo(s) for APK releases.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (uiState.lastLabScanEpochMillis > 0L) {
                        Text(
                            text = "Last Lab scan: ${UiFormatters.formatEpochMillis(uiState.lastLabScanEpochMillis)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    val progress = uiState.labScanProgress
                    if (uiState.isScanningLab) {
                        if (progress != null && progress.total > 0) {
                            LinearProgressIndicator(
                                progress = { progress.scanned.toFloat() / progress.total.toFloat() },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "Scanning ${progress.scanned} / ${progress.total}: ${progress.currentRepo}",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "Listing repositories…",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }

                    Button(
                        onClick = onScanLabClick,
                        enabled = !uiState.isScanningLab && uiState.settings.hasUsername,
                    ) {
                        Text(if (uiState.isScanningLab) "Scanning Lab…" else "Scan Lab")
                    }
                }
            }
        }

        item(key = "lab_rate_banner") {
            RateLimitBanner(
                message = uiState.bannerMessage,
                rateLimit = uiState.rateLimit,
                isRateLimited = uiState.isRateLimited,
                onDismiss = onDismissBanner,
            )
        }

        if (uiState.labApps.isEmpty() && !uiState.isScanningLab) {
            item(key = "lab_empty") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (uiState.lastLabScanEpochMillis == 0L) {
                                "Lab not scanned yet"
                            } else {
                                "No Lab APK releases found"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (uiState.lastLabScanEpochMillis == 0L) {
                                "Tap \"Scan Lab\" above to discover one-time APK releases. Repos without meta.json still support direct APK install."
                            } else {
                                "None of the scanned non-daily repositories currently have a latest GitHub Release containing an .apk asset."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(
                items = uiState.labApps,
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
