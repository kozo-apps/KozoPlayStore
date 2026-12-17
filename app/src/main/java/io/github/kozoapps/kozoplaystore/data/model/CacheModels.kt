package io.github.kozoapps.kozoplaystore.data.model

import kotlinx.serialization.Serializable

/**
 * Versioned on-disk cache snapshot persisted in `context.filesDir/kozo_cache_v1.json`.
 * Bump [CURRENT_SCHEMA_VERSION] and add explicit migration or safe fallback in `LocalCacheStore`
 * whenever fields change incompatibly.
 */
@Serializable
data class AppCacheSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val cachedUsername: String = "",
    val httpCache: Map<String, CachedHttpResponse> = emptyMap(),
    val dailyApps: List<CachedAppRelease> = emptyList(),
    val labRepos: List<CachedRepoSummary> = emptyList(),
    val labApps: List<CachedAppRelease> = emptyList(),
    val selfUpdateRelease: CachedAppRelease? = null,
    val labResolvedPackages: Map<String, String> = emptyMap(),
    val lastDailySyncEpochMillis: Long = 0L,
    val lastLabScanEpochMillis: Long = 0L,
    val rateLimit: RateLimitInfo? = null,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 1
    }
}

@Serializable
data class CachedHttpResponse(
    val etag: String? = null,
    val body: String,
    val nextLinkUrl: String? = null,
    val storedAtEpochMillis: Long = 0L,
)

@Serializable
data class CachedRepoSummary(
    val name: String,
    val fullName: String,
    val description: String? = null,
    val topics: List<String> = emptyList(),
    val htmlUrl: String = "",
    val archived: Boolean = false,
)

@Serializable
data class CachedAppRelease(
    val repoName: String,
    val repoFullName: String,
    val description: String? = null,
    val repoHtmlUrl: String = "",
    val isDaily: Boolean,
    val tagName: String,
    val releaseName: String? = null,
    val releaseNotes: String? = null,
    val publishedAt: String? = null,
    val apkFileName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long = 0L,
    val meta: ReleaseMeta? = null,
    val metaParseError: String? = null,
)
