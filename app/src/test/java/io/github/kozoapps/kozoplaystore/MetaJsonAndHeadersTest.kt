package io.github.kozoapps.kozoplaystore

import io.github.kozoapps.kozoplaystore.data.remote.LinkHeaderParser
import io.github.kozoapps.kozoplaystore.data.remote.MetaJsonParser
import io.github.kozoapps.kozoplaystore.data.remote.MetaParseResult
import io.github.kozoapps.kozoplaystore.data.remote.RateLimitParser
import okhttp3.Headers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetaJsonAndHeadersTest {

    private val validSha = "a".repeat(64)

    @Test
    fun `parses valid meta json with optional changelog and unknown extra keys`() {
        val raw = """
            {
              "packageName": "io.github.kozoapps.demo",
              "versionCode": 12,
              "versionName": "1.2.0",
              "apkFileName": "demo-release.apk",
              "sha256": "${validSha.uppercase()}",
              "changelog": "Added dark mode",
              "extraFutureField": true
            }
        """.trimIndent()

        val result = MetaJsonParser.parse(raw)
        assertTrue(result is MetaParseResult.Valid)
        val meta = (result as MetaParseResult.Valid).meta
        assertEquals("io.github.kozoapps.demo", meta.packageName)
        assertEquals(12, meta.versionCode)
        assertEquals("1.2.0", meta.versionName)
        assertEquals("demo-release.apk", meta.apkFileName)
        assertEquals(validSha, meta.sha256)
        assertEquals("Added dark mode", meta.changelog)
    }

    @Test
    fun `parses valid meta json when optional changelog is omitted`() {
        val raw = """
            {
              "packageName": "io.github.kozoapps.demo",
              "versionCode": 3,
              "versionName": "0.3.0",
              "apkFileName": "app-release.apk",
              "sha256": "$validSha"
            }
        """.trimIndent()

        val result = MetaJsonParser.parse(raw)
        assertTrue(result is MetaParseResult.Valid)
        val meta = (result as MetaParseResult.Valid).meta
        assertNull(meta.changelog)
        assertEquals(3, meta.versionCode)
    }

    @Test
    fun `rejects malformed json, non-positive versionCode, and invalid sha256`() {
        assertTrue(MetaJsonParser.parse("{not valid json") is MetaParseResult.Malformed)
        assertTrue(
            MetaJsonParser.parse(
                """{"packageName":"a.b","versionCode":0,"versionName":"1.0","apkFileName":"a.apk","sha256":"$validSha"}"""
            ) is MetaParseResult.Malformed
        )
        assertTrue(
            MetaJsonParser.parse(
                """{"packageName":"a.b","versionCode":1,"versionName":"1.0","apkFileName":"a.apk","sha256":"short"}"""
            ) is MetaParseResult.Malformed
        )
    }

    @Test
    fun `parses GitHub rate-limit headers accurately`() {
        val headers = Headers.headersOf(
            "x-ratelimit-limit", "60",
            "x-ratelimit-remaining", "42",
            "x-ratelimit-reset", "1765999999",
        )
        val parsed = RateLimitParser.parse(headers, nowEpochMillis = 123456L)
        assertEquals(60, parsed?.limit)
        assertEquals(42, parsed?.remaining)
        assertEquals(1765999999L, parsed?.resetEpochSeconds)
        assertEquals(123456L, parsed?.updatedAtEpochMillis)
    }

    @Test
    fun `parses Link header next url for pagination`() {
        val link = """<https://api.github.com/users/kozo/repos?per_page=100&type=owner&page=2>; rel="next", <https://api.github.com/users/kozo/repos?per_page=100&type=owner&page=3>; rel="last""""
        assertEquals(
            "https://api.github.com/users/kozo/repos?per_page=100&type=owner&page=2",
            LinkHeaderParser.parseNextUrl(link),
        )
        assertNull(LinkHeaderParser.parseNextUrl("""<https://api.github.com/x?page=1>; rel="prev""""))
    }
}
