package io.github.kozoapps.kozoplaystore.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.kozoapps.kozoplaystore.BuildConfig
import io.github.kozoapps.kozoplaystore.ui.StoreUiState
import io.github.kozoapps.kozoplaystore.ui.components.UiFormatters

@Composable
fun SettingsScreen(
    uiState: StoreUiState,
    onSaveUsername: (String) -> Unit,
    onSaveSelfRepo: (String) -> Unit,
    onClearCache: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var usernameField by rememberSaveable { mutableStateOf(uiState.settings.githubUsername) }
    var selfRepoField by rememberSaveable { mutableStateOf(uiState.settings.effectiveSelfRepo) }

    LaunchedEffect(uiState.settings.githubUsername) {
        if (usernameField.isBlank() && uiState.settings.githubUsername.isNotBlank()) {
            usernameField = uiState.settings.githubUsername
        }
    }
    LaunchedEffect(uiState.settings.effectiveSelfRepo) {
        selfRepoField = uiState.settings.effectiveSelfRepo
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "github_source_card") {
            SettingsCard(title = "GitHub Source") {
                OutlinedTextField(
                    value = usernameField,
                    onValueChange = { usernameField = it },
                    label = { Text("GitHub username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { onSaveUsername(usernameField) },
                    enabled = usernameField.isNotBlank(),
                ) {
                    Text("Save Username & Refresh")
                }

                OutlinedTextField(
                    value = selfRepoField,
                    onValueChange = { selfRepoField = it },
                    label = { Text("Self-update repo (owner/repo)") },
                    supportingText = { Text("Default: ${BuildConfig.SELF_REPO}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onSaveSelfRepo(selfRepoField) }) {
                        Text("Save Self-Repo")
                    }
                    if (selfRepoField != BuildConfig.SELF_REPO) {
                        OutlinedButton(
                            onClick = {
                                selfRepoField = BuildConfig.SELF_REPO
                                onSaveSelfRepo("")
                            }
                        ) {
                            Text("Reset Default")
                        }
                    }
                }
            }
        }

        item(key = "rate_limit_card") {
            SettingsCard(title = "GitHub API Rate Limit (Unauthenticated)") {
                val rl = uiState.rateLimit
                if (rl != null) {
                    Text(
                        text = "Remaining: ${rl.remaining} / ${rl.limit} requests per hour",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = UiFormatters.formatEpochSecondsAsResetTime(rl.resetEpochSeconds),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (rl.updatedAtEpochMillis > 0L) {
                        Text(
                            text = "Observed: ${UiFormatters.formatEpochMillis(rl.updatedAtEpochMillis)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Text(
                        text = "No GitHub API responses recorded yet. Unauthenticated requests have a 60 req/hr IP quota.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "ETag conditional requests (If-None-Match) are persisted locally so 304 Not Modified refreshes do not consume GitHub's primary quota.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item(key = "permissions_card") {
            SettingsCard(title = "Install Permissions & Privacy") {
                Text(
                    text = "Install unknown apps: " +
                        if (uiState.canRequestPackageInstalls) "Allowed" else "Not allowed",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                OutlinedButton(onClick = onOpenUnknownSources) {
                    Text("Open Unknown App Sources Settings")
                }
                Text(
                    text = "Why QUERY_ALL_PACKAGES is used: KozoPlayStore discovers app package names dynamically from each repository's release meta.json and queries Android's PackageManager strictly to compare installed versionCode values against remote releases. No app inventory ever leaves your device, and all installations require your explicit Android system confirmation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item(key = "cache_card") {
            SettingsCard(title = "Local Cache") {
                Text(
                    text = "Clears cached repository/release snapshots, stored HTTP ETags, and any temporary downloaded APK files in app cache.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onClearCache) {
                    Text("Clear Cache & ETags")
                }
            }
        }

        item(key = "about_card") {
            SettingsCard(title = "About KozoPlayStore") {
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Application ID: ${BuildConfig.APPLICATION_ID}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Auth mode: Public unauthenticated GitHub REST API only (zero tokens stored).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            content()
        }
    }
}
