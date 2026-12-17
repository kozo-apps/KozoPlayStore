package io.github.kozoapps.kozoplaystore.domain

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.github.kozoapps.kozoplaystore.data.model.CachedAppRelease
import io.github.kozoapps.kozoplaystore.data.model.GitHubRepoDto

object TopicFilter {
    const val DAILY_APK_TOPIC = "daily-apk"

    fun isDailyRepo(topics: List<String>): Boolean =
        topics.any { it.equals(DAILY_APK_TOPIC, ignoreCase = true) }

    fun partition(repos: List<GitHubRepoDto>): Pair<List<GitHubRepoDto>, List<GitHubRepoDto>> {
        val daily = mutableListOf<GitHubRepoDto>()
        val lab = mutableListOf<GitHubRepoDto>()
        for (repo in repos) {
            if (isDailyRepo(repo.topics)) {
                daily.add(repo)
            } else {
                lab.add(repo)
            }
        }
        return daily to lab
    }
}

enum class AppInstallStatus(val sortOrder: Int) {
    UPDATE_AVAILABLE(0),
    NOT_INSTALLED(1),
    UP_TO_DATE(2),
}

data class InstalledAppInfo(
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
)

object VersionComparator {
    fun classify(remoteVersionCode: Int, installed: InstalledAppInfo?): AppInstallStatus {
        if (installed == null) return AppInstallStatus.NOT_INSTALLED
        return if (remoteVersionCode.toLong() > installed.versionCode) {
            AppInstallStatus.UPDATE_AVAILABLE
        } else {
            AppInstallStatus.UP_TO_DATE
        }
    }

    fun isSelfUpdateAvailable(remoteVersionCode: Int, currentVersionCode: Int): Boolean =
        remoteVersionCode > currentVersionCode
}

interface InstalledAppDetector {
    fun getInstalledInfo(packageName: String): InstalledAppInfo?
    fun getPackageNameFromApk(apkPath: String): String?
}

class AndroidInstalledAppDetector(
    private val context: Context,
) : InstalledAppDetector {

    override fun getInstalledInfo(packageName: String): InstalledAppInfo? {
        if (packageName.isBlank()) return null
        return try {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            InstalledAppInfo(
                packageName = packageName,
                versionCode = code,
                versionName = info.versionName.orEmpty(),
            )
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    override fun getPackageNameFromApk(apkPath: String): String? {
        return try {
            val pm = context.packageManager
            val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkPath, 0)
            }
            archiveInfo?.packageName
        } catch (_: Exception) {
            null
        }
    }
}

data class AppEntry(
    val release: CachedAppRelease,
    val resolvedPackageName: String?,
    val installed: InstalledAppInfo?,
    val status: AppInstallStatus,
) {
    val repoFullName: String get() = release.repoFullName
    val repoName: String get() = release.repoName
    val hasMetaJson: Boolean get() = release.meta != null
    val latestVersionName: String get() = release.meta?.versionName ?: release.tagName
    val latestVersionCode: Int? get() = release.meta?.versionCode
    val effectiveChangelog: String? get() = release.meta?.changelog?.takeIf { it.isNotBlank() }
        ?: release.releaseNotes?.takeIf { it.isNotBlank() }
}

data class SelfUpdateInfo(
    val release: CachedAppRelease,
    val currentVersionCode: Int,
    val currentVersionName: String,
    val remoteVersionCode: Int,
    val remoteVersionName: String,
) {
    val isUpdateAvailable: Boolean
        get() = VersionComparator.isSelfUpdateAvailable(remoteVersionCode, currentVersionCode)
}
