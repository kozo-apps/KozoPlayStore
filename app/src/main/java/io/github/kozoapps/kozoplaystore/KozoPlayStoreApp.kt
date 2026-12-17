package io.github.kozoapps.kozoplaystore

import android.app.Application
import io.github.kozoapps.kozoplaystore.data.local.LocalCacheStore
import io.github.kozoapps.kozoplaystore.data.local.SettingsStore
import io.github.kozoapps.kozoplaystore.data.remote.GitHubApiClient
import io.github.kozoapps.kozoplaystore.domain.AndroidInstalledAppDetector
import io.github.kozoapps.kozoplaystore.domain.StoreRepository
import io.github.kozoapps.kozoplaystore.installer.ApkDownloader
import io.github.kozoapps.kozoplaystore.installer.ApkInstaller
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class AppContainer(application: Application) {
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val settingsStore: SettingsStore = SettingsStore(application)

    val cacheStore: LocalCacheStore = LocalCacheStore(
        cacheFile = File(application.filesDir, "kozo_cache_v1.json"),
    )

    val apiClient: GitHubApiClient = GitHubApiClient(
        httpClient = httpClient,
        responseCache = cacheStore,
        userAgent = "KozoPlayStore/${BuildConfig.VERSION_NAME}",
    )

    val installedDetector: AndroidInstalledAppDetector = AndroidInstalledAppDetector(application)

    val repository: StoreRepository = StoreRepository(
        apiClient = apiClient,
        cacheStore = cacheStore,
        settingsStore = settingsStore,
        installedDetector = installedDetector,
        currentVersionCode = BuildConfig.VERSION_CODE,
        currentVersionName = BuildConfig.VERSION_NAME,
    )

    val apkDownloader: ApkDownloader = ApkDownloader(
        httpClient = httpClient,
        cacheRootDir = application.cacheDir,
        userAgent = "KozoPlayStore/${BuildConfig.VERSION_NAME}",
    )

    val apkInstaller: ApkInstaller = ApkInstaller(application)
}

class KozoPlayStoreApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Clean up any stale APK files older than 1 hour left over from prior sessions.
        container.apkDownloader.cleanupStaleApks(maxAgeMillis = TimeUnit.HOURS.toMillis(1))
    }
}
