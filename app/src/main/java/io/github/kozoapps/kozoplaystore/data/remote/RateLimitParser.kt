package io.github.kozoapps.kozoplaystore.data.remote

import io.github.kozoapps.kozoplaystore.data.model.RateLimitInfo
import okhttp3.Headers

object RateLimitParser {
    fun parse(headers: Headers, nowEpochMillis: Long = System.currentTimeMillis()): RateLimitInfo? {
        val remaining = headers["x-ratelimit-remaining"]?.trim()?.toIntOrNull()
        val reset = headers["x-ratelimit-reset"]?.trim()?.toLongOrNull()
        val limit = headers["x-ratelimit-limit"]?.trim()?.toIntOrNull()

        if (remaining == null && reset == null && limit == null) {
            return null
        }

        return RateLimitInfo(
            limit = limit ?: 60,
            remaining = remaining ?: 0,
            resetEpochSeconds = reset ?: 0L,
            updatedAtEpochMillis = nowEpochMillis,
        )
    }
}

object LinkHeaderParser {
    private val nextLinkRegex = Regex("""<([^>]+)>\s*;\s*rel="next"""")

    fun parseNextUrl(linkHeader: String?): String? {
        if (linkHeader.isNullOrBlank()) return null
        return nextLinkRegex.find(linkHeader)?.groupValues?.getOrNull(1)
    }
}
