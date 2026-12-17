package io.github.kozoapps.kozoplaystore

import io.github.kozoapps.kozoplaystore.installer.ApkDownloadResult
import io.github.kozoapps.kozoplaystore.installer.ApkDownloader
import io.github.kozoapps.kozoplaystore.installer.Sha256VerificationResult
import io.github.kozoapps.kozoplaystore.installer.Sha256Verifier
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream

class ApkDownloaderAndSha256Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var downloader: ApkDownloader

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        downloader = ApkDownloader(
            httpClient = OkHttpClient(),
            cacheRootDir = tempFolder.root,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `sha256 verifier matches known digest and detects mismatch`() {
        val payload = "kozo-play-store-apk-bytes".toByteArray()
        val expected = Sha256Verifier.computeHex(ByteArrayInputStream(payload))
        val file = tempFolder.newFile("sample.apk").apply { writeBytes(payload) }

        val ok = Sha256Verifier.verify(file, expected.uppercase())
        assertTrue(ok is Sha256VerificationResult.Verified)

        val bad = Sha256Verifier.verify(file, "0".repeat(64))
        assertTrue(bad is Sha256VerificationResult.Mismatch)
    }

    @Test
    fun `downloader verifies matching sha256 and retains apk in cacheDir apks`() = runTest {
        val apkBytes = "fake-signed-apk-content-v1".toByteArray()
        val expectedSha = Sha256Verifier.computeHex(ByteArrayInputStream(apkBytes))

        server.enqueue(MockResponse().setResponseCode(200).setBody(String(apkBytes)))
        val progressEvents = mutableListOf<Long>()

        val result = downloader.downloadAndVerify(
            downloadUrl = server.url("/releases/app-release.apk").toString(),
            fileName = "app-release.apk",
            expectedSha256 = expectedSha,
            onProgress = { progressEvents.add(it.bytesDownloaded) },
        )

        assertTrue(result is ApkDownloadResult.Success)
        val success = result as ApkDownloadResult.Success
        assertTrue(success.apkFile.isFile)
        assertEquals("apks", success.apkFile.parentFile?.name)
        assertEquals(expectedSha, success.sha256)
        assertTrue(progressEvents.isNotEmpty())
        assertEquals(apkBytes.size.toLong(), progressEvents.last())
    }

    @Test
    fun `downloader deletes file and aborts on sha256 mismatch`() = runTest {
        val apkBytes = "tampered-apk-payload".toByteArray()
        server.enqueue(MockResponse().setResponseCode(200).setBody(String(apkBytes)))

        val result = downloader.downloadAndVerify(
            downloadUrl = server.url("/releases/bad.apk").toString(),
            fileName = "bad.apk",
            expectedSha256 = "f".repeat(64),
        )

        assertTrue(result is ApkDownloadResult.Sha256Mismatch)
        val remainingFiles = downloader.apksDir.listFiles()?.toList().orEmpty()
        assertFalse(
            "Corrupted APK must be deleted immediately on SHA-256 mismatch",
            remainingFiles.any { it.name.endsWith("bad.apk") },
        )
    }

    @Test
    fun `downloader succeeds without expectedSha256 for Lab fallback releases`() = runTest {
        val apkBytes = "lab-experiment-apk".toByteArray()
        server.enqueue(MockResponse().setResponseCode(200).setBody(String(apkBytes)))

        val result = downloader.downloadAndVerify(
            downloadUrl = server.url("/releases/lab.apk").toString(),
            fileName = "lab.apk",
            expectedSha256 = null,
        )

        assertTrue(result is ApkDownloadResult.Success)
        val success = result as ApkDownloadResult.Success
        assertTrue(success.apkFile.isFile)
        assertEquals(64, success.sha256.length)
    }
}
