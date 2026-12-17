package io.github.kozoapps.kozoplaystore.data.local

import io.github.kozoapps.kozoplaystore.data.model.AppCacheSnapshot
import io.github.kozoapps.kozoplaystore.data.model.CachedHttpResponse
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

interface HttpResponseCache {
    suspend fun get(url: String): CachedHttpResponse?
    suspend fun put(url: String, entry: CachedHttpResponse)
}

/**
 * Thread-safe, atomic JSON file cache with explicit schema versioning.
 * On schema mismatch or corrupted JSON, falls back safely to an empty snapshot.
 */
class LocalCacheStore(
    private val cacheFile: File,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    },
) : HttpResponseCache {

    private val mutex = Mutex()
    private var memorySnapshot: AppCacheSnapshot? = null

    suspend fun loadSnapshot(): AppCacheSnapshot = mutex.withLock {
        loadSnapshotLocked()
    }

    suspend fun updateSnapshot(transform: (AppCacheSnapshot) -> AppCacheSnapshot): AppCacheSnapshot =
        mutex.withLock {
            val current = loadSnapshotLocked()
            val updated = transform(current).copy(schemaVersion = AppCacheSnapshot.CURRENT_SCHEMA_VERSION)
            writeSnapshotLocked(updated)
            memorySnapshot = updated
            updated
        }

    suspend fun clearAll(): AppCacheSnapshot = mutex.withLock {
        val empty = AppCacheSnapshot(schemaVersion = AppCacheSnapshot.CURRENT_SCHEMA_VERSION)
        memorySnapshot = empty
        if (cacheFile.exists()) {
            cacheFile.delete()
        }
        empty
    }

    override suspend fun get(url: String): CachedHttpResponse? = mutex.withLock {
        loadSnapshotLocked().httpCache[url]
    }

    override suspend fun put(url: String, entry: CachedHttpResponse) = mutex.withLock {
        val current = loadSnapshotLocked()
        val updated = current.copy(
            schemaVersion = AppCacheSnapshot.CURRENT_SCHEMA_VERSION,
            httpCache = current.httpCache + (url to entry),
        )
        writeSnapshotLocked(updated)
        memorySnapshot = updated
    }

    private fun loadSnapshotLocked(): AppCacheSnapshot {
        memorySnapshot?.let { return it }
        val loaded = readAndMigrateFromDisk()
        memorySnapshot = loaded
        return loaded
    }

    private fun readAndMigrateFromDisk(): AppCacheSnapshot {
        if (!cacheFile.isFile) {
            return AppCacheSnapshot()
        }
        return try {
            val raw = cacheFile.readText()
            if (raw.isBlank()) {
                AppCacheSnapshot()
            } else {
                val decoded = json.decodeFromString<AppCacheSnapshot>(raw)
                migrateIfNeeded(decoded)
            }
        } catch (_: Exception) {
            // Safe fallback on corrupt or incompatible cache file: reset cleanly.
            runCatching { cacheFile.delete() }
            AppCacheSnapshot()
        }
    }

    private fun migrateIfNeeded(snapshot: AppCacheSnapshot): AppCacheSnapshot {
        return when (snapshot.schemaVersion) {
            AppCacheSnapshot.CURRENT_SCHEMA_VERSION -> snapshot
            else -> {
                // Future schema versions should add explicit migrations here.
                // Unknown or older incompatible versions fall back safely to an empty cache.
                AppCacheSnapshot(schemaVersion = AppCacheSnapshot.CURRENT_SCHEMA_VERSION)
            }
        }
    }

    private fun writeSnapshotLocked(snapshot: AppCacheSnapshot) {
        cacheFile.parentFile?.mkdirs()
        val tempFile = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
        tempFile.writeText(json.encodeToString(snapshot))
        if (!tempFile.renameTo(cacheFile)) {
            tempFile.copyTo(cacheFile, overwrite = true)
            tempFile.delete()
        }
    }
}
