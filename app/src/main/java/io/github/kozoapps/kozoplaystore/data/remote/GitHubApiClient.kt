package io.github.kozoapps.kozoplaystore.data.remote

import io.github.kozoapps.kozoplaystore.data.local.HttpResponseCache
import io.github.kozoapps.kozoplaystore.data.model.CachedHttpResponse
import io.github.kozoapps.kozoplaystore.data.model.GitHubReleaseDto
import io.github.kozoapps.kozoplaystore.data.model.GitHubRepoDto
import io.github.kozoapps.kozoplaystore.data.model.RateLimitInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class RateLimitExceededException(
    val rateLimit: RateLimitInfo?,
    val httpCode: Int,
    message: String = "GitHub API rate limit exceeded (HTTP $httpCode)",
) : IOException(message)

class GitHubApiException(
    val httpCode: Int,
    message: String,
) : IOException(message)

data class ApiCallResult<T>(
    val data: T,
    val fromCache304: Boolean,
    val rateLimit: RateLimitInfo?,
)

/**
 * Public, unauthenticated GitHub REST API client (no PATs, no auth tokens).
 * Persists per-URL ETags and sends `If-None-Match` so `304 Not Modified` responses
 * reuse cached payloads without consuming the 60 req/hr unauthenticated quota.
 */
class GitHubApiClient(
    private val httpClient: OkHttpClient,
    private val responseCache: HttpResponseCache,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val userAgent: String = "KozoPlayStore",
    private val json: Json = MetaJsonParser.json,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val normalizedBaseUrl = baseUrl.trimEnd('/')

    suspend fun fetchUserRepos(username: String): ApiCallResult<List<GitHubRepoDto>> {
        val encodedUser = username.trim()
        require(encodedUser.isNotEmpty()) { "GitHub username must not be blank" }

        val allRepos = mutableListOf<GitHubRepoDto>()
        var nextUrl: String? = "$normalizedBaseUrl/users/$encodedUser/repos?per_page=100&type=owner"
        var allFrom304 = true
        var latestRateLimit: RateLimitInfo? = null
        var pageCount = 0

        while (nextUrl != null && pageCount < MAX_PAGES) {
            pageCount++
            val response = executeConditionalGet(nextUrl)
            latestRateLimit = response.rateLimit ?: latestRateLimit
            if (!response.fromCache304) {
                allFrom304 = false
            }
            val pageRepos = json.decodeFromString<List<GitHubRepoDto>>(response.body)
            allRepos.addAll(pageRepos)
            nextUrl = response.nextLinkUrl
        }

        return ApiCallResult(
            data = allRepos,
            fromCache304 = allFrom304 && pageCount > 0,
            rateLimit = latestRateLimit,
        )
    }

    suspend fun fetchLatestRelease(repoFullName: String): ApiCallResult<GitHubReleaseDto?> {
        val cleanedRepo = repoFullName.trim().trim('/')
        val url = "$normalizedBaseUrl/repos/$cleanedRepo/releases/latest"
        val response = executeConditionalGet(url, allowNotFound = true)
            ?: return ApiCallResult(data = null, fromCache304 = false, rateLimit = null)

        if (response.notFound) {
            return ApiCallResult(data = null, fromCache304 = false, rateLimit = response.rateLimit)
        }

        val release = json.decodeFromString<GitHubReleaseDto>(response.body)
        return ApiCallResult(
            data = release,
            fromCache304 = response.fromCache304,
            rateLimit = response.rateLimit,
        )
    }

    suspend fun fetchMetaJson(downloadUrl: String): MetaParseResult = withContext(Dispatchers.IO) {
        val cached = responseCache.get(downloadUrl)
        val requestBuilder = Request.Builder()
            .url(downloadUrl)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json, text/plain, */*")

        if (!cached?.etag.isNullOrBlank()) {
            requestBuilder.header("If-None-Match", cached!!.etag!!)
        }

        httpClient.newCall(requestBuilder.build()).execute().use { response ->
            val rawBody = when (response.code) {
                304 -> cached?.body
                    ?: return@withContext MetaParseResult.Malformed("304 received without cached meta.json")
                in 200..299 -> {
                    val text = response.body?.string().orEmpty()
                    val etag = response.header("ETag")
                    responseCache.put(
                        downloadUrl,
                        CachedHttpResponse(
                            etag = etag,
                            body = text,
                            storedAtEpochMillis = nowProvider(),
                        ),
                    )
                    text
                }
                else -> return@withContext MetaParseResult.Malformed(
                    "Failed to download meta.json (HTTP ${response.code})"
                )
            }
            MetaJsonParser.parse(rawBody)
        }
    }

    private data class ConditionalHttpResult(
        val body: String,
        val nextLinkUrl: String?,
        val fromCache304: Boolean,
        val rateLimit: RateLimitInfo?,
        val notFound: Boolean = false,
    )

    private suspend fun executeConditionalGet(
        url: String,
        allowNotFound: Boolean = false,
    ): ConditionalHttpResult = withContext(Dispatchers.IO) {
        val cached = responseCache.get(url)
        val requestBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", userAgent)

        if (!cached?.etag.isNullOrBlank()) {
            requestBuilder.header("If-None-Match", cached!!.etag!!)
        }

        httpClient.newCall(requestBuilder.build()).execute().use { response ->
            val rateLimit = RateLimitParser.parse(response.headers, nowProvider())
            when (response.code) {
                304 -> {
                    if (cached == null) {
                        throw GitHubApiException(304, "Received 304 Not Modified without cached payload")
                    }
                    ConditionalHttpResult(
                        body = cached.body,
                        nextLinkUrl = cached.nextLinkUrl,
                        fromCache304 = true,
                        rateLimit = rateLimit,
                    )
                }
                in 200..299 -> {
                    val body = response.body?.string().orEmpty()
                    val etag = response.header("ETag")
                    val nextLink = LinkHeaderParser.parseNextUrl(response.header("Link"))
                    responseCache.put(
                        url,
                        CachedHttpResponse(
                            etag = etag,
                            body = body,
                            nextLinkUrl = nextLink,
                            storedAtEpochMillis = nowProvider(),
                        ),
                    )
                    ConditionalHttpResult(
                        body = body,
                        nextLinkUrl = nextLink,
                        fromCache304 = false,
                        rateLimit = rateLimit,
                    )
                }
                404 -> {
                    if (allowNotFound) {
                        ConditionalHttpResult(
                            body = "",
                            nextLinkUrl = null,
                            fromCache304 = false,
                            rateLimit = rateLimit,
                            notFound = true,
                        )
                    } else {
                        throw GitHubApiException(404, "GitHub resource not found (HTTP 404)")
                    }
                }
                403, 429 -> {
                    val bodySnippet = response.body?.string().orEmpty()
                    val isRateLimited = response.code == 429 ||
                        rateLimit?.remaining == 0 ||
                        bodySnippet.contains("rate limit", ignoreCase = true)
                    if (isRateLimited) {
                        throw RateLimitExceededException(
                            rateLimit = rateLimit,
                            httpCode = response.code,
                            message = "GitHub unauthenticated API rate limit reached (HTTP ${response.code})",
                        )
                    }
                    throw GitHubApiException(response.code, "GitHub API returned HTTP ${response.code}")
                }
                else -> {
                    throw GitHubApiException(response.code, "GitHub API error (HTTP ${response.code})")
                }
            }
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.github.com"
        private const val MAX_PAGES = 20
    }
}
