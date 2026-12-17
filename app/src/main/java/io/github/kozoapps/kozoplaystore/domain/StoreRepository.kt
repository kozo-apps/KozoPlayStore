package io.github.kozoapps.kozoplaystore.domain

import io.github.kozoapps.kozoplaystore.BuildConfig
import io.github.kozoapps.kozoplaystore.data.local.LocalCacheStore
import io.github.kozoapps.kozoplaystore.data.local.SettingsStore
import io.github.kozoapps.kozoplaystore.data.model.AppCacheSnapshot
import io.github.kozoapps.kozoplaystore.data.model.CachedAppRelease
import io.github.kozoapps.kozoplaystore.data.model.CachedRepoSummary
import io.github.kozoapps.kozoplaystore.data.model.GitHubReleaseDto
import io.github.kozoapps.kozoplaystore.data.model.GitHubRepoDto
import io.github.kozoapps.kozoplaystore.data.model.RateLimitInfo
import io.github.kozoapps.kozoplaystore.data.remote.GitHubApiClient
import io.github.kozoapps.kozoplaystore.data.remote.MetaParseResult
import io.github.kozoapps.kozoplaystore.data.remote.RateLimitExceededException
import java.io.IOException

data class StoreSnapshot(
    val dailyApps: List<AppEntry>,
    val labRepos: List<CachedRepoSummary>,
    val labApps: List<AppEntry>,
    val selfUpdate: SelfUpdateInfo?,
    val rateLimit: RateLimitInfo?,
    val lastDailySyncEpochMillis: Long,
    val lastLabScanEpochMillis: Long,
    val bannerMessage: String? = null,
    val isRateLimited: Boolean = false,
)

data class LabScanProgress(
    val scanned: Int,
    val total: Int,
    val currentRepo: String,
)

class StoreRepository(
    private val apiClient: GitHubApiClient,
    private val cacheStore: LocalCacheStore,
    private val settingsStore: SettingsStore?,
    private val installedDetector: InstalledAppDetector,
    private val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    private val currentVersionName: String = BuildConfig.VERSION_NAME,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun loadCachedSnapshot(): StoreSnapshot {
        val snapshot = cacheStore.loadSnapshot()
        return snapshot.toStoreSnapshot()
    }

    suspend fun recomputeInstalledStatus(): StoreSnapshot {
        val snapshot = cacheStore.loadSnapshot()
        return snapshot.toStoreSnapshot()
    }

    suspend fun recordResolvedLabPackage(repoFullName: String, packageName: String): StoreSnapshot {
        if (packageName.isBlank()) return loadCachedSnapshot()
        val updated = cacheStore.updateSnapshot { current ->
            current.copy(
                labResolvedPackages = current.labResolvedPackages + (repoFullName to packageName),
            )
        }
        return updated.toStoreSnapshot()
    }

    suspend fun clearCache(): StoreSnapshot {
        val empty = cacheStore.clearAll()
        return empty.toStoreSnapshot()
    }

    suspend fun refreshDailyAndSelfUpdate(
        username: String,
        selfRepoSlug: String,
    ): StoreSnapshot {
        val trimmedUser = username.trim()
        val trimmedSelfRepo = selfRepoSlug.trim().trim('/')
        var latestRateLimit: RateLimitInfo? = cacheStore.loadSnapshot().rateLimit

        if (trimmedUser.isBlank()) {
            return cacheStore.loadSnapshot().toStoreSnapshot()
        }

        val previousSnapshot = cacheStore.loadSnapshot()
        val isSameUser = previousSnapshot.cachedUsername.equals(trimmedUser, ignoreCase = true)

        try {
            val reposResult = apiClient.fetchUserRepos(trimmedUser)
            latestRateLimit = reposResult.rateLimit ?: latestRateLimit
            latestRateLimit?.let { persistRateLimit(it) }

            val (dailyRepos, labRepos) = TopicFilter.partition(reposResult.data)
            val dailyReleases = mutableListOf<CachedAppRelease>()
            var rateLimitHitMessage: String? = null
            var isRateLimited = false

            for (repo in dailyRepos) {
                try {
                    val releaseResult = apiClient.fetchLatestRelease(repo.fullName)
                    latestRateLimit = releaseResult.rateLimit ?: latestRateLimit
                    val release = releaseResult.data ?: continue
                    val cachedRelease = buildCachedRelease(
                        repoName = repo.name,
                        repoFullName = repo.fullName,
                        description = repo.description,
                        repoHtmlUrl = repo.htmlUrl,
                        isDaily = true,
                        release = release,
                    )
                    if (cachedRelease != null) {
                        dailyReleases.add(cachedRelease)
                    }
                } catch (e: RateLimitExceededException) {
                    latestRateLimit = e.rateLimit ?: latestRateLimit
                    rateLimitHitMessage =
                        "GitHub API rate limit reached while refreshing Daily apps. Showing cached results."
                    isRateLimited = true
                    break
                } catch (_: IOException) {
                    // Preserve previously cached entry for this repo if transient network error occurs
                    previousSnapshot.dailyApps
                        .firstOrNull { it.repoFullName.equals(repo.fullName, ignoreCase = true) }
                        ?.let { dailyReleases.add(it) }
                }
            }

            // Self-update check via the same /releases/latest + meta.json pipeline
            var selfRelease: CachedAppRelease? = dailyReleases.firstOrNull {
                it.repoFullName.equals(trimmedSelfRepo, ignoreCase = true)
            }
            if (selfRelease == null && trimmedSelfRepo.contains("/") && !isRateLimited) {
                try {
                    val selfResult = apiClient.fetchLatestRelease(trimmedSelfRepo)
                    latestRateLimit = selfResult.rateLimit ?: latestRateLimit
                    val release = selfResult.data
                    if (release != null) {
                        val repoShortName = trimmedSelfRepo.substringAfterLast('/')
                        selfRelease = buildCachedRelease(
                            repoName = repoShortName,
                            repoFullName = trimmedSelfRepo,
                            description = "KozoPlayStore self-update",
                            repoHtmlUrl = "https://github.com/$trimmedSelfRepo",
                            isDaily = true,
                            release = release,
                        )
                    }
                } catch (e: RateLimitExceededException) {
                    latestRateLimit = e.rateLimit ?: latestRateLimit
                    rateLimitHitMessage =
                        "GitHub API rate limit reached during self-update check."
                    isRateLimited = true
                } catch (_: IOException) {
                    selfRelease = previousSnapshot.selfUpdateRelease
                }
            }

            latestRateLimit?.let { persistRateLimit(it) }

            val mergedDaily = if (isRateLimited && dailyReleases.isEmpty() && isSameUser) {
                previousSnapshot.dailyApps
            } else if (isRateLimited && isSameUser) {
                val fetchedNames = dailyReleases.map { it.repoFullName.lowercase() }.toSet()
                dailyReleases + previousSnapshot.dailyApps.filter {
                    it.repoFullName.lowercase() !in fetchedNames
                }
            } else {
                dailyReleases
            }

            val updatedSnapshot = cacheStore.updateSnapshot { current ->
                current.copy(
                    cachedUsername = trimmedUser,
                    dailyApps = mergedDaily,
                    labRepos = labRepos.map { it.toSummary() },
                    labApps = if (isSameUser) current.labApps else emptyList(),
                    selfUpdateRelease = selfRelease ?: if (isSameUser) current.selfUpdateRelease else null,
                    lastDailySyncEpochMillis = nowProvider(),
                    lastLabScanEpochMillis = if (isSameUser) current.lastLabScanEpochMillis else 0L,
                    rateLimit = latestRateLimit ?: current.rateLimit,
                )
            }
            return updatedSnapshot.toStoreSnapshot(
                bannerMessage = rateLimitHitMessage,
                isRateLimited = isRateLimited,
            )
        } catch (e: RateLimitExceededException) {
            latestRateLimit = e.rateLimit ?: latestRateLimit
            latestRateLimit?.let { persistRateLimit(it) }
            val updated = cacheStore.updateSnapshot { current ->
                current.copy(rateLimit = latestRateLimit ?: current.rateLimit)
            }
            return updated.toStoreSnapshot(
                bannerMessage = "GitHub API rate limit reached (HTTP ${e.httpCode}). Showing cached data.",
                isRateLimited = true,
            )
        } catch (e: IOException) {
            return previousSnapshot.toStoreSnapshot(
                bannerMessage = "Unable to refresh from GitHub: ${e.message ?: "Network error"}. Showing cached data.",
                isRateLimited = false,
            )
        }
    }

    suspend fun scanLabRepos(
        username: String,
        onProgress: (LabScanProgress) -> Unit = {},
    ): StoreSnapshot {
        val trimmedUser = username.trim()
        var snapshot = cacheStore.loadSnapshot()
        var latestRateLimit = snapshot.rateLimit

        if (trimmedUser.isBlank()) {
            return snapshot.toStoreSnapshot(bannerMessage = "Set a GitHub username first.")
        }

        // If Lab repo list hasn't been fetched for this user yet, fetch repo list first.
        if (snapshot.labRepos.isEmpty() || !snapshot.cachedUsername.equals(trimmedUser, ignoreCase = true)) {
            try {
                val reposResult = apiClient.fetchUserRepos(trimmedUser)
                latestRateLimit = reposResult.rateLimit ?: latestRateLimit
                latestRateLimit?.let { persistRateLimit(it) }
                val (_, labRepos) = TopicFilter.partition(reposResult.data)
                snapshot = cacheStore.updateSnapshot { current ->
                    current.copy(
                        cachedUsername = trimmedUser,
                        labRepos = labRepos.map { it.toSummary() },
                        rateLimit = latestRateLimit ?: current.rateLimit,
                    )
                }
            } catch (e: RateLimitExceededException) {
                latestRateLimit = e.rateLimit ?: latestRateLimit
                latestRateLimit?.let { persistRateLimit(it) }
                val updated = cacheStore.updateSnapshot {
                    it.copy(rateLimit = latestRateLimit ?: it.rateLimit)
                }
                return updated.toStoreSnapshot(
                    bannerMessage = "GitHub API rate limit reached while listing Lab repos. Showing cached data.",
                    isRateLimited = true,
                )
            } catch (e: IOException) {
                return snapshot.toStoreSnapshot(
                    bannerMessage = "Network error while listing Lab repos: ${e.message ?: "offline"}",
                )
            }
        }

        val reposToScan = snapshot.labRepos
        val foundLabApps = mutableListOf<CachedAppRelease>()
        var bannerMessage: String? = null
        var isRateLimited = false

        for ((index, repo) in reposToScan.withIndex()) {
            onProgress(LabScanProgress(scanned = index + 1, total = reposToScan.size, currentRepo = repo.name))
            try {
                val releaseResult = apiClient.fetchLatestRelease(repo.fullName)
                latestRateLimit = releaseResult.rateLimit ?: latestRateLimit
                val release = releaseResult.data ?: continue
                val cachedRelease = buildCachedRelease(
                    repoName = repo.name,
                    repoFullName = repo.fullName,
                    description = repo.description,
                    repoHtmlUrl = repo.htmlUrl,
                    isDaily = false,
                    release = release,
                )
                if (cachedRelease != null) {
                    foundLabApps.add(cachedRelease)
                }
            } catch (e: RateLimitExceededException) {
                latestRateLimit = e.rateLimit ?: latestRateLimit
                bannerMessage =
                    "Rate limit reached after scanning $index of ${reposToScan.size} Lab repos. Showing available results."
                isRateLimited = true
                break
            } catch (_: IOException) {
                snapshot.labApps
                    .firstOrNull { it.repoFullName.equals(repo.fullName, ignoreCase = true) }
                    ?.let { foundLabApps.add(it) }
            }
        }

        latestRateLimit?.let { persistRateLimit(it) }

        val mergedLabApps = if (isRateLimited) {
            val fetched = foundLabApps.map { it.repoFullName.lowercase() }.toSet()
            foundLabApps + snapshot.labApps.filter { it.repoFullName.lowercase() !in fetched }
        } else {
            foundLabApps
        }

        val updatedSnapshot = cacheStore.updateSnapshot { current ->
            current.copy(
                labApps = mergedLabApps,
                lastLabScanEpochMillis = nowProvider(),
                rateLimit = latestRateLimit ?: current.rateLimit,
            )
        }
        return updatedSnapshot.toStoreSnapshot(
            bannerMessage = bannerMessage,
            isRateLimited = isRateLimited,
        )
    }

    private suspend fun buildCachedRelease(
        repoName: String,
        repoFullName: String,
        description: String?,
        repoHtmlUrl: String,
        isDaily: Boolean,
        release: GitHubReleaseDto,
    ): CachedAppRelease? {
        val apkAssets = release.assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        if (apkAssets.isEmpty()) return null

        val metaAsset = release.assets.firstOrNull { it.name.equals("meta.json", ignoreCase = true) }
        var parsedMeta = null as io.github.kozoapps.kozoplaystore.data.model.ReleaseMeta?
        var metaError: String? = null

        if (metaAsset != null) {
            when (val result = try {
                apiClient.fetchMetaJson(metaAsset.browserDownloadUrl)
            } catch (e: IOException) {
                MetaParseResult.Malformed("Failed to fetch meta.json: ${e.message ?: "network error"}")
            }) {
                is MetaParseResult.Valid -> parsedMeta = result.meta
                is MetaParseResult.Malformed -> metaError = result.reason
            }
        }

        val chosenApk = parsedMeta?.let { meta ->
            apkAssets.firstOrNull { it.name.equals(meta.apkFileName, ignoreCase = true) }
        } ?: apkAssets.first()

        return CachedAppRelease(
            repoName = repoName,
            repoFullName = repoFullName,
            description = description,
            repoHtmlUrl = repoHtmlUrl,
            isDaily = isDaily,
            tagName = release.tagName,
            releaseName = release.name,
            releaseNotes = release.body,
            publishedAt = release.publishedAt,
            apkFileName = chosenApk.name,
            apkDownloadUrl = chosenApk.browserDownloadUrl,
            apkSizeBytes = chosenApk.size,
            meta = parsedMeta,
            metaParseError = metaError,
        )
    }

    private suspend fun persistRateLimit(info: RateLimitInfo) {
        settingsStore?.saveRateLimit(info)
    }

    private fun GitHubRepoDto.toSummary(): CachedRepoSummary = CachedRepoSummary(
        name = name,
        fullName = fullName,
        description = description,
        topics = topics,
        htmlUrl = htmlUrl,
        archived = archived,
    )

    private fun AppCacheSnapshot.toStoreSnapshot(
        bannerMessage: String? = null,
        isRateLimited: Boolean = false,
    ): StoreSnapshot {
        val dailyEntries = dailyApps.map { release ->
            val pkg = release.meta?.packageName
            val installed = pkg?.let { installedDetector.getInstalledInfo(it) }
            val status = when {
                release.meta != null -> VersionComparator.classify(release.meta.versionCode, installed)
                installed != null -> AppInstallStatus.UP_TO_DATE
                else -> AppInstallStatus.NOT_INSTALLED
            }
            AppEntry(
                release = release,
                resolvedPackageName = pkg,
                installed = installed,
                status = status,
            )
        }.sortedWith(
            compareBy<AppEntry> { it.status.sortOrder }
                .thenBy { it.repoName.lowercase() }
        )

        val labEntries = labApps.map { release ->
            val pkg = release.meta?.packageName ?: labResolvedPackages[release.repoFullName]
            val installed = pkg?.let { installedDetector.getInstalledInfo(it) }
            val status = when {
                release.meta != null -> VersionComparator.classify(release.meta.versionCode, installed)
                installed != null -> AppInstallStatus.UP_TO_DATE
                else -> AppInstallStatus.NOT_INSTALLED
            }
            AppEntry(
                release = release,
                resolvedPackageName = pkg,
                installed = installed,
                status = status,
            )
        }.sortedWith(
            compareBy<AppEntry> { it.status.sortOrder }
                .thenBy { it.repoName.lowercase() }
        )

        val selfUpdate = selfUpdateRelease?.let { release ->
            val meta = release.meta
            if (meta != null) {
                SelfUpdateInfo(
                    release = release,
                    currentVersionCode = currentVersionCode,
                    currentVersionName = currentVersionName,
                    remoteVersionCode = meta.versionCode,
                    remoteVersionName = meta.versionName,
                )
            } else {
                null
            }
        }

        return StoreSnapshot(
            dailyApps = dailyEntries,
            labRepos = labRepos,
            labApps = labEntries,
            selfUpdate = selfUpdate,
            rateLimit = rateLimit,
            lastDailySyncEpochMillis = lastDailySyncEpochMillis,
            lastLabScanEpochMillis = lastLabScanEpochMillis,
            bannerMessage = bannerMessage,
            isRateLimited = isRateLimited,
        )
    }
}
