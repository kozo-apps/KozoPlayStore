package io.github.kozoapps.kozoplaystore

import io.github.kozoapps.kozoplaystore.data.model.GitHubRepoDto
import io.github.kozoapps.kozoplaystore.domain.AppInstallStatus
import io.github.kozoapps.kozoplaystore.domain.InstalledAppInfo
import io.github.kozoapps.kozoplaystore.domain.TopicFilter
import io.github.kozoapps.kozoplaystore.domain.VersionComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopicAndVersionLogicTest {

    @Test
    fun `daily-apk topic partitions daily and lab repos case-insensitively`() {
        val repos = listOf(
            GitHubRepoDto(name = "notes", fullName = "kozo/notes", topics = listOf("android", "daily-apk")),
            GitHubRepoDto(name = "camera", fullName = "kozo/camera", topics = listOf("DAILY-APK")),
            GitHubRepoDto(name = "experiment", fullName = "kozo/experiment", topics = listOf("kotlin", "compose")),
            GitHubRepoDto(name = "untagged", fullName = "kozo/untagged", topics = emptyList()),
        )

        val (daily, lab) = TopicFilter.partition(repos)

        assertEquals(listOf("notes", "camera"), daily.map { it.name })
        assertEquals(listOf("experiment", "untagged"), lab.map { it.name })
    }

    @Test
    fun `versionCode comparison classifies update available, up to date, and not installed strictly`() {
        assertEquals(
            AppInstallStatus.NOT_INSTALLED,
            VersionComparator.classify(remoteVersionCode = 5, installed = null),
        )
        assertEquals(
            AppInstallStatus.UPDATE_AVAILABLE,
            VersionComparator.classify(
                remoteVersionCode = 6,
                installed = InstalledAppInfo("io.example.app", versionCode = 5L, versionName = "1.0.5"),
            ),
        )
        assertEquals(
            AppInstallStatus.UP_TO_DATE,
            VersionComparator.classify(
                remoteVersionCode = 5,
                installed = InstalledAppInfo("io.example.app", versionCode = 5L, versionName = "1.0.5"),
            ),
        )
        assertEquals(
            AppInstallStatus.UP_TO_DATE,
            VersionComparator.classify(
                remoteVersionCode = 4,
                installed = InstalledAppInfo("io.example.app", versionCode = 5L, versionName = "1.0.5"),
            ),
        )
    }

    @Test
    fun `self update triggers only when remote versionCode is strictly greater`() {
        assertTrue(VersionComparator.isSelfUpdateAvailable(remoteVersionCode = 2, currentVersionCode = 1))
        assertFalse(VersionComparator.isSelfUpdateAvailable(remoteVersionCode = 1, currentVersionCode = 1))
        assertFalse(VersionComparator.isSelfUpdateAvailable(remoteVersionCode = 1, currentVersionCode = 2))
    }
}
