package io.github.kozoapps.kozoplaystore

import io.github.kozoapps.kozoplaystore.data.local.LocalCacheStore
import io.github.kozoapps.kozoplaystore.data.remote.GitHubApiClient
import io.github.kozoapps.kozoplaystore.domain.AppInstallStatus
import io.github.kozoapps.kozoplaystore.domain.InstalledAppDetector
import io.github.kozoapps.kozoplaystore.domain.InstalledAppInfo
import io.github.kozoapps.kozoplaystore.domain.StoreRepository
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GitHubApiClientAndRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var cacheFile: File
    private lateinit var cacheStore: LocalCacheStore
    private lateinit var apiClient: GitHubApiClient

    private val validSha = "b".repeat(64)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        cacheFile = File(tempFolder.root, "kozo_cache_v1.json")
        cacheStore = LocalCacheStore(cacheFile)
        apiClient = GitHubApiClient(
            httpClient = OkHttpClient(),
            responseCache = cacheStore,
            baseUrl = server.url("").toString().trimEnd('/'),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `ETag is persisted and 304 Not Modified reuses cached body and Link pagination`() = runTest {
        val page2Url = server.url("/users/kozo/repos?per_page=100&type=owner&page=2").toString()

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("ETag", "\"etag-page-1\"")
                .addHeader("Link", "<$page2Url>; rel=\"next\"")
                .addHeader("x-ratelimit-limit", "60")
                .addHeader("x-ratelimit-remaining", "59")
                .addHeader("x-ratelimit-reset", "1766000000")
                .setBody("""[{"id":1,"name":"daily-one","full_name":"kozo/daily-one","topics":["daily-apk"]}]""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("ETag", "\"etag-page-2\"")
                .addHeader("x-ratelimit-limit", "60")
                .addHeader("x-ratelimit-remaining", "58")
                .addHeader("x-ratelimit-reset", "1766000000")
                .setBody("""[{"id":2,"name":"lab-two","full_name":"kozo/lab-two","topics":[]}]""")
        )

        val first = apiClient.fetchUserRepos("kozo")
        assertFalse(first.fromCache304)
        assertEquals(listOf("daily-one", "lab-two"), first.data.map { it.name })
        assertEquals(58, first.rateLimit?.remaining)

        // Second call returns 304 for both pages; verify If-None-Match was sent and cached data reused.
        server.enqueue(
            MockResponse()
                .setResponseCode(304)
                .addHeader("x-ratelimit-limit", "60")
                .addHeader("x-ratelimit-remaining", "58")
                .addHeader("x-ratelimit-reset", "1766000000")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(304)
                .addHeader("x-ratelimit-limit", "60")
                .addHeader("x-ratelimit-remaining", "58")
                .addHeader("x-ratelimit-reset", "1766000000")
        )

        val second = apiClient.fetchUserRepos("kozo")
        assertTrue(second.fromCache304)
        assertEquals(listOf("daily-one", "lab-two"), second.data.map { it.name })

        // Consume first 2 requests then inspect conditional requests 3 & 4
        server.takeRequest()
        server.takeRequest()
        val req3 = server.takeRequest()
        val req4 = server.takeRequest()
        assertEquals("\"etag-page-1\"", req3.getHeader("If-None-Match"))
        assertEquals("\"etag-page-2\"", req4.getHeader("If-None-Match"))
    }

    @Test
    fun `daily refresh skips Lab releases, detects self-update, handles 404, and Lab scan supports malformed meta fallback`() =
        runTest {
            val dailyMetaUrl = server.url("/dl/daily-meta.json").toString()
            val selfMetaUrl = server.url("/dl/self-meta.json").toString()
            val badLabMetaUrl = server.url("/dl/bad-meta.json").toString()

            val fakeDetector = object : InstalledAppDetector {
                override fun getInstalledInfo(packageName: String): InstalledAppInfo? = when (packageName) {
                    "io.github.kozo.dailyapp" -> InstalledAppInfo(packageName, versionCode = 1L, versionName = "1.0.0")
                    else -> null
                }

                override fun getPackageNameFromApk(apkPath: String): String? = null
            }

            val repo = StoreRepository(
                apiClient = apiClient,
                cacheStore = cacheStore,
                settingsStore = null,
                installedDetector = fakeDetector,
                currentVersionCode = 1,
                currentVersionName = "1.0.0",
            )

            // 1. /users/kozo/repos: 1 daily app, 1 daily without release, 1 lab repo without meta, 1 lab repo with bad meta
            server.enqueue(
                MockResponse().setResponseCode(200)
                    .addHeader("x-ratelimit-remaining", "55")
                    .addHeader("x-ratelimit-reset", "1766001234")
                    .setBody(
                        """
                        [
                          {"id":1,"name":"DailyApp","full_name":"kozo/DailyApp","description":"Daily tool","topics":["daily-apk"]},
                          {"id":2,"name":"NoReleaseDaily","full_name":"kozo/NoReleaseDaily","topics":["daily-apk"]},
                          {"id":3,"name":"LabPlain","full_name":"kozo/LabPlain","description":"Experiment","topics":[]},
                          {"id":4,"name":"LabBadMeta","full_name":"kozo/LabBadMeta","description":"Broken meta","topics":[]}
                        ]
                        """.trimIndent()
                    )
            )
            // 2. /repos/kozo/DailyApp/releases/latest
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "id": 10,
                      "tag_name": "v2.0.0",
                      "published_at": "2026-12-10T10:00:00Z",
                      "assets": [
                        {"id": 100, "name": "daily-release.apk", "size": 1024, "browser_download_url": "${server.url("/dl/daily.apk")}"},
                        {"id": 101, "name": "meta.json", "size": 120, "browser_download_url": "$dailyMetaUrl"}
                      ]
                    }
                    """.trimIndent()
                )
            )
            // 3. /dl/daily-meta.json
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"packageName":"io.github.kozo.dailyapp","versionCode":2,"versionName":"2.0.0","apkFileName":"daily-release.apk","sha256":"$validSha","changelog":"v2 notes"}"""
                )
            )
            // 4. /repos/kozo/NoReleaseDaily/releases/latest -> 404
            server.enqueue(MockResponse().setResponseCode(404))
            // 5. Self-update check: /repos/kozo/KozoPlayStore/releases/latest
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "id": 20,
                      "tag_name": "v1.1.0",
                      "published_at": "2026-12-12T10:00:00Z",
                      "assets": [
                        {"id": 200, "name": "store.apk", "size": 2048, "browser_download_url": "${server.url("/dl/store.apk")}"},
                        {"id": 201, "name": "meta.json", "size": 120, "browser_download_url": "$selfMetaUrl"}
                      ]
                    }
                    """.trimIndent()
                )
            )
            // 6. /dl/self-meta.json
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"packageName":"io.github.kozoapps.kozoplaystore","versionCode":2,"versionName":"1.1.0","apkFileName":"store.apk","sha256":"$validSha"}"""
                )
            )

            val dailySnapshot = repo.refreshDailyAndSelfUpdate(
                username = "kozo",
                selfRepoSlug = "kozo/KozoPlayStore",
            )

            // Only 6 requests were made (Lab repos were NOT queried!)
            assertEquals(6, server.requestCount)
            assertEquals(1, dailySnapshot.dailyApps.size)
            assertEquals(AppInstallStatus.UPDATE_AVAILABLE, dailySnapshot.dailyApps[0].status)
            assertEquals(2, dailySnapshot.labRepos.size)
            assertTrue(dailySnapshot.labApps.isEmpty())
            assertNotNull(dailySnapshot.selfUpdate)
            assertTrue(dailySnapshot.selfUpdate!!.isUpdateAvailable)

            // Now tap "Scan Lab": LabPlain has no meta.json, LabBadMeta has malformed meta.json.
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "id": 30,
                      "tag_name": "v0.1-exp",
                      "assets": [
                        {"id": 300, "name": "exp.apk", "size": 512, "browser_download_url": "${server.url("/dl/exp.apk")}"}
                      ]
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "id": 31,
                      "tag_name": "v0.2-exp",
                      "assets": [
                        {"id": 301, "name": "badmeta.apk", "size": 512, "browser_download_url": "${server.url("/dl/badmeta.apk")}"},
                        {"id": 302, "name": "meta.json", "size": 15, "browser_download_url": "$badLabMetaUrl"}
                      ]
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(MockResponse().setResponseCode(200).setBody("{invalid json"))

            val labSnapshot = repo.scanLabRepos("kozo")
            assertEquals(2, labSnapshot.labApps.size)
            val badMetaApp = labSnapshot.labApps.first { it.repoName == "LabBadMeta" }
            assertNull(badMetaApp.release.meta)
            assertNotNull(badMetaApp.release.metaParseError)
            assertEquals("v0.2-exp", badMetaApp.latestVersionName)

            // Verify graceful rate-limit fallback (HTTP 403 with remaining=0 preserves cached Daily data)
            server.enqueue(
                MockResponse()
                    .setResponseCode(403)
                    .addHeader("x-ratelimit-limit", "60")
                    .addHeader("x-ratelimit-remaining", "0")
                    .addHeader("x-ratelimit-reset", "1766009999")
                    .setBody("""{"message":"API rate limit exceeded"}""")
            )
            val rateLimitedSnapshot = repo.refreshDailyAndSelfUpdate(
                username = "kozo",
                selfRepoSlug = "kozo/KozoPlayStore",
            )
            assertTrue(rateLimitedSnapshot.isRateLimited)
            assertEquals(1, rateLimitedSnapshot.dailyApps.size)
            assertEquals(0, rateLimitedSnapshot.rateLimit?.remaining)
            assertNotNull(rateLimitedSnapshot.bannerMessage)
        }

    @Test
    fun `LocalCacheStore falls back cleanly on corrupt json or unknown schema version`() = runTest {
        cacheFile.writeText("{corrupt-json")
        val corruptStore = LocalCacheStore(cacheFile)
        assertTrue(corruptStore.loadSnapshot().dailyApps.isEmpty())

        cacheFile.writeText("""{"schemaVersion":999,"cachedUsername":"old"}""")
        val futureSchemaStore = LocalCacheStore(cacheFile)
        assertEquals("", futureSchemaStore.loadSnapshot().cachedUsername)
    }
}
