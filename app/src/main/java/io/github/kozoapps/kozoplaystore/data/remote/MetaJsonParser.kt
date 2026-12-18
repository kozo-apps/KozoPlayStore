package io.github.kozoapps.kozoplaystore.data.remote

import io.github.kozoapps.kozoplaystore.data.model.ReleaseMeta
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

sealed interface MetaParseResult {
    data class Valid(val meta: ReleaseMeta) : MetaParseResult
    data class Malformed(val reason: String) : MetaParseResult
}

object MetaJsonParser {
    private val sha256Regex = Regex("^[0-9a-fA-F]{64}$")

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    fun parse(rawJson: String): MetaParseResult {
        if (rawJson.isBlank()) {
            return MetaParseResult.Malformed("meta.json is empty")
        }
        val parsed = try {
            json.decodeFromString<ReleaseMeta>(rawJson)
        } catch (e: SerializationException) {
            return MetaParseResult.Malformed("Invalid meta.json format: ${e.message ?: "parse error"}")
        } catch (e: IllegalArgumentException) {
            return MetaParseResult.Malformed("Invalid meta.json payload: ${e.message ?: "parse error"}")
        }

        val normalizedSha = parsed.sha256.trim().lowercase()
        return when {
            parsed.packageName.isBlank() ->
                MetaParseResult.Malformed("meta.json missing packageName")
            parsed.versionCode <= 0 ->
                MetaParseResult.Malformed("meta.json versionCode must be positive")
            parsed.versionName.isBlank() ->
                MetaParseResult.Malformed("meta.json missing versionName")
            parsed.apkFileName.isBlank() ->
                MetaParseResult.Malformed("meta.json missing apkFileName")
            !sha256Regex.matches(normalizedSha) ->
                MetaParseResult.Malformed("meta.json sha256 must be a 64-character hex digest")
            else -> MetaParseResult.Valid(
                parsed.copy(
                    packageName = parsed.packageName.trim(),
                    versionName = parsed.versionName.trim(),
                    apkFileName = parsed.apkFileName.trim(),
                    sha256 = normalizedSha,
                    changelog = parsed.changelog?.takeIf { it.isNotBlank() },
                )
            )
        }
    }
}
