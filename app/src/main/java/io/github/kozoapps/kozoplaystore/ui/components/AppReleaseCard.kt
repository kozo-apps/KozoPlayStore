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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kozoapps.kozoplaystore.domain.AppEntry
import io.github.kozoapps.kozoplaystore.domain.AppInstallStatus
import io.github.kozoapps.kozoplaystore.ui.InstallTaskState

@Composable
fun AppReleaseCard(
    entry: AppEntry,
    installState: InstallTaskState,
    onInstallOrUpdateClick: () -> Unit,
    onOpenClick: (String) -> Unit,
    onUninstallConflictClick: (String) -> Unit,
    onOpenUnknownSources: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var notesExpanded by rememberSaveable(entry.repoFullName) { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.repoName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!entry.resolvedPackageName.isNullOrBlank()) {
                        Text(
                            text = entry.resolvedPackageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                StatusBadge(entry = entry)
            }

            if (!entry.release.description.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = entry.release.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            val latestLabel = buildString {
                append("Latest: ")
                append(entry.latestVersionName)
                entry.latestVersionCode?.let { append(" ($it)") }
            }
            val installedLabel = entry.installed?.let { inst ->
                "Installed: ${inst.versionName.ifBlank { "?" }} (${inst.versionCode})"
            } ?: if (entry.hasMetaJson) {
                "Installed: Not installed"
            } else {
                "Tag: ${entry.release.tagName} • ${entry.release.apkFileName}"
            }

            Text(
                text = "$installedLabel  •  $latestLabel",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                modifier = Modifier.padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Published ${UiFormatters.formatIsoDate(entry.release.publishedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val sizeLabel = UiFormatters.formatBytes(entry.release.apkSizeBytes)
                if (sizeLabel.isNotBlank()) {
                    Text(
                        text = "• $sizeLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (entry.hasMetaJson) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = "SHA-256 verified via meta.json",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            if (!entry.hasMetaJson && entry.release.metaParseError != null) {
                Text(
                    text = "Fallback APK mode (meta.json unavailable: ${entry.release.metaParseError})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            val notes = entry.effectiveChangelog
            if (notes != null) {
                TextButton(
                    onClick = { notesExpanded = !notesExpanded },
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Text(if (notesExpanded) "Hide release notes" else "Show release notes")
                    Icon(
                        imageVector = if (notesExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                AnimatedVisibility(visible = notesExpanded) {
                    Text(
                        text = notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }

            InstallTaskProgressSection(
                installState = installState,
                fallbackPackageName = entry.resolvedPackageName,
                onUninstallConflictClick = onUninstallConflictClick,
                onOpenUnknownSources = onOpenUnknownSources,
            )

            Spacer(modifier = Modifier.height(10.dp))

            val isBusy = installState is InstallTaskState.Downloading ||
                installState is InstallTaskState.Verifying ||
                installState is InstallTaskState.Installing

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val primaryLabel = when {
                    installState is InstallTaskState.Error -> "Retry"
                    installState is InstallTaskState.Downloading -> "Downloading..."
                    installState is InstallTaskState.Verifying -> "Verifying..."
                    installState is InstallTaskState.Installing -> "Installing..."
                    entry.status == AppInstallStatus.UPDATE_AVAILABLE -> "Update"
                    entry.status == AppInstallStatus.UP_TO_DATE && entry.resolvedPackageName != null -> "Open"
                    else -> "Install"
                }

                Button(
                    onClick = {
                        if (installState !is InstallTaskState.Error &&
                            entry.status == AppInstallStatus.UP_TO_DATE &&
                            entry.resolvedPackageName != null
                        ) {
                            onOpenClick(entry.resolvedPackageName)
                        } else {
                            onInstallOrUpdateClick()
                        }
                    },
                    enabled = !isBusy,
                ) {
                    Text(primaryLabel)
                }

                if (entry.status == AppInstallStatus.UPDATE_AVAILABLE && entry.resolvedPackageName != null) {
                    OutlinedButton(
                        onClick = { onOpenClick(entry.resolvedPackageName) },
                        enabled = !isBusy,
                    ) {
                        Text("Open")
                    }
                } else if (entry.status == AppInstallStatus.UP_TO_DATE && !entry.hasMetaJson) {
                    OutlinedButton(
                        onClick = onInstallOrUpdateClick,
                        enabled = !isBusy,
                    ) {
                        Text("Reinstall")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(entry: AppEntry) {
    val (label, containerColor, labelColor) = when {
        !entry.release.isDaily && !entry.hasMetaJson -> Triple(
            "Lab APK",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        entry.status == AppInstallStatus.UPDATE_AVAILABLE -> Triple(
            "Update available",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        entry.status == AppInstallStatus.UP_TO_DATE -> Triple(
            "Up to date",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
        else -> Triple(
            "Not installed",
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    AssistChip(
        onClick = {},
        enabled = false,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        colors = AssistChipDefaults.assistChipColors(
            disabledContainerColor = containerColor,
            disabledLabelColor = labelColor,
        ),
        border = null,
    )
}
