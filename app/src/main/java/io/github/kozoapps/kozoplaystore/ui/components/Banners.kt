package io.github.kozoapps.kozoplaystore.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.kozoapps.kozoplaystore.BuildConfig
import io.github.kozoapps.kozoplaystore.data.model.RateLimitInfo
import io.github.kozoapps.kozoplaystore.domain.SelfUpdateInfo
import io.github.kozoapps.kozoplaystore.ui.InstallTaskState

@Composable
fun SelfUpdateBanner(
    selfUpdate: SelfUpdateInfo,
    installState: InstallTaskState,
    onInstallClick: () -> Unit,
    onUninstallConflictClick: (String) -> Unit,
    onOpenUnknownSources: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var notesExpanded by rememberSaveable { mutableStateOf(false) }
    val changelog = selfUpdate.release.meta?.changelog?.takeIf { it.isNotBlank() }
        ?: selfUpdate.release.releaseNotes?.takeIf { it.isNotBlank() }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.SystemUpdate,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "KozoPlayStore update available",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "v${selfUpdate.currentVersionName} (${selfUpdate.currentVersionCode}) -> " +
                            "v${selfUpdate.remoteVersionName} (${selfUpdate.remoteVersionCode})",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            if (changelog != null) {
                TextButton(
                    onClick = { notesExpanded = !notesExpanded },
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Text(if (notesExpanded) "Hide release notes" else "Release notes")
                    Icon(
                        imageVector = if (notesExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                AnimatedVisibility(visible = notesExpanded) {
                    Text(
                        text = changelog,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }

            InstallTaskProgressSection(
                installState = installState,
                fallbackPackageName = BuildConfig.APPLICATION_ID,
                onUninstallConflictClick = onUninstallConflictClick,
                onOpenUnknownSources = onOpenUnknownSources,
            )

            Spacer(modifier = Modifier.height(8.dp))

            val isBusy = installState is InstallTaskState.Downloading ||
                installState is InstallTaskState.Verifying ||
                installState is InstallTaskState.Installing

            Button(
                onClick = onInstallClick,
                enabled = !isBusy,
            ) {
                Text(
                    when (installState) {
                        is InstallTaskState.Error -> "Retry Self-Update"
                        is InstallTaskState.Downloading -> "Downloading..."
                        is InstallTaskState.Verifying -> "Verifying..."
                        is InstallTaskState.Installing -> "Installing..."
                        InstallTaskState.Idle -> "Update KozoPlayStore"
                    }
                )
            }
        }
    }
}

@Composable
fun RateLimitBanner(
    message: String?,
    rateLimit: RateLimitInfo?,
    isRateLimited: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showQuotaWarning = isRateLimited || rateLimit?.isExhausted == true || rateLimit?.isLow == true
    val displayText = message ?: if (rateLimit != null && showQuotaWarning) {
        "GitHub unauthenticated API quota: ${rateLimit.remaining}/${rateLimit.limit} remaining. " +
            UiFormatters.formatEpochSecondsAsResetTime(rateLimit.resetEpochSeconds)
    } else {
        null
    }

    if (displayText == null) return

    val isErrorStyle = isRateLimited || rateLimit?.isExhausted == true
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isErrorStyle) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
            contentColor = if (isErrorStyle) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (isErrorStyle) Icons.Filled.Warning else Icons.Filled.Info,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (rateLimit != null && rateLimit.resetEpochSeconds > 0L && message != null) {
                    Text(
                        text = "Quota: ${rateLimit.remaining}/${rateLimit.limit} • " +
                            UiFormatters.formatEpochSecondsAsResetTime(rateLimit.resetEpochSeconds),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            if (message != null) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun FirstLaunchSetupCard(
    onSaveUsername: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val suggestedOwner = remember { BuildConfig.SELF_REPO.substringBefore("/", "kozo-apps") }
    var usernameInput by rememberSaveable { mutableStateOf("") }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Connect a GitHub username",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "KozoPlayStore scans public GitHub releases without tokens or sign-in. " +
                    "Repositories tagged with the \"daily-apk\" topic appear on Daily; all other repositories stay in Lab until you scan on demand.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = usernameInput,
                onValueChange = { usernameInput = it },
                label = { Text("GitHub username") },
                placeholder = { Text(suggestedOwner) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (usernameInput.isNotBlank()) onSaveUsername(usernameInput)
                    }
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = { onSaveUsername(usernameInput) },
                    enabled = usernameInput.isNotBlank(),
                ) {
                    Text("Save & Scan")
                }
                if (suggestedOwner.isNotBlank() && usernameInput != suggestedOwner) {
                    OutlinedButton(onClick = { usernameInput = suggestedOwner }) {
                        Text("Use $suggestedOwner")
                    }
                }
            }
        }
    }
}

@Composable
fun InstallTaskProgressSection(
    installState: InstallTaskState,
    fallbackPackageName: String?,
    onUninstallConflictClick: (String) -> Unit,
    onOpenUnknownSources: () -> Unit,
) {
    when (installState) {
        InstallTaskState.Idle -> Unit

        is InstallTaskState.Downloading -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val fraction = installState.progress.fraction
                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val pct = (fraction * 100).toInt()
                    Text(
                        text = "Downloading… $pct% (${UiFormatters.formatBytes(installState.progress.bytesDownloaded)} / " +
                            "${UiFormatters.formatBytes(installState.progress.totalBytes)})",
                        style = MaterialTheme.typography.labelSmall,
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "Downloading… ${UiFormatters.formatBytes(installState.progress.bytesDownloaded)}",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }

        InstallTaskState.Verifying -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = "Verifying SHA-256 checksum…",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }

        InstallTaskState.Installing -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = "Handing off to Android installer…",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }

        is InstallTaskState.Error -> {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = installState.message,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    val conflictPkg = installState.conflictPackageName ?: fallbackPackageName
                    if (installState.isSigningConflict && !conflictPkg.isNullOrBlank()) {
                        OutlinedButton(onClick = { onUninstallConflictClick(conflictPkg) }) {
                            Text("Uninstall existing app")
                        }
                    }
                    if (installState.requiresUnknownSourcesPermission) {
                        OutlinedButton(onClick = onOpenUnknownSources) {
                            Text("Open Unknown App Settings")
                        }
                    }
                }
            }
        }
    }
}
