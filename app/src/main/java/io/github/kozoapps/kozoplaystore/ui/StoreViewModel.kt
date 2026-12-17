package io.github.kozoapps.kozoplaystore.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.kozoapps.kozoplaystore.AppContainer
import io.github.kozoapps.kozoplaystore.data.local.SettingsStore
import io.github.kozoapps.kozoplaystore.data.local.UserSettings
import io.github.kozoapps.kozoplaystore.data.model.CachedAppRelease
import io.github.kozoapps.kozoplaystore.data.model.CachedRepoSummary
import io.github.kozoapps.kozoplaystore.data.model.RateLimitInfo
import io.github.kozoapps.kozoplaystore.domain.AppEntry
import io.github.kozoapps.kozoplaystore.domain.AppInstallStatus
import io.github.kozoapps.kozoplaystore.domain.InstalledAppDetector
import io.github.kozoapps.kozoplaystore.domain.LabScanProgress
import io.github.kozoapps.kozoplaystore.domain.SelfUpdateInfo
import io.github.kozoapps.kozoplaystore.domain.StoreRepository
import io.github.kozoapps.kozoplaystore.domain.StoreSnapshot
import io.github.kozoapps.kozoplaystore.installer.ApkDownloadResult
import io.github.kozoapps.kozoplaystore.installer.ApkDownloader
import io.github.kozoapps.kozoplaystore.installer.ApkInstaller
import io.github.kozoapps.kozoplaystore.installer.DownloadProgress
import io.github.kozoapps.kozoplaystore.installer.InstallCallbackEvent
import io.github.kozoapps.kozoplaystore.installer.InstallEventBus
import io.github.kozoapps.kozoplaystore.installer.InstallFailureKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class StoreTab {
    DAILY,
    LAB,
    SETTINGS,
}

sealed interface InstallTaskState {
    data object Idle : InstallTaskState
    data class Downloading(val progress: DownloadProgress) : InstallTaskState
    data object Verifying : InstallTaskState
    data object Installing : InstallTaskState
    data class Error(
        val message: String,
        val isSigningConflict: Boolean = false,
        val conflictPackageName: String? = null,
        val requiresUnknownSourcesPermission: Boolean = false,
    ) : InstallTaskState
}

data class StoreUiState(
    val settingsLoaded: Boolean = false,
    val settings: UserSettings = UserSettings(),
    val selectedTab: StoreTab = StoreTab.DAILY,
    val dailyApps: List<AppEntry> = emptyList(),
    val labRepos: List<CachedRepoSummary> = emptyList(),
    val labApps: List<AppEntry> = emptyList(),
    val selfUpdate: SelfUpdateInfo? = null,
    val rateLimit: RateLimitInfo? = null,
    val lastDailySyncEpochMillis: Long = 0L,
    val lastLabScanEpochMillis: Long = 0L,
    val isRefreshingDaily: Boolean = false,
    val isScanningLab: Boolean = false,
    val labScanProgress: LabScanProgress? = null,
    val bannerMessage: String? = null,
    val isRateLimited: Boolean = false,
    val canRequestPackageInstalls: Boolean = false,
    val installStates: Map<String, InstallTaskState> = emptyMap(),
) {
    val dailyUpdatesCount: Int
        get() = dailyApps.count { it.status == AppInstallStatus.UPDATE_AVAILABLE }
}

sealed interface UiEffect {
    data class LaunchIntent(val intent: Intent) : UiEffect
    data class ShowMessage(val message: String) : UiEffect
}

class StoreViewModel(
    private val settingsStore: SettingsStore,
    private val repository: StoreRepository,
    private val apkDownloader: ApkDownloader,
    private val apkInstaller: ApkInstaller,
    private val installedDetector: InstalledAppDetector,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        StoreUiState(canRequestPackageInstalls = apkInstaller.canRequestPackageInstalls())
    )
    val uiState: StateFlow<StoreUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 16)
    val effects: SharedFlow<UiEffect> = _effects.asSharedFlow()

    init {
        observeSettings()
        observeInstallEvents()
        bootstrapFromCacheAndRefresh()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { userSettings ->
                _uiState.update { state ->
                    state.copy(
                        settingsLoaded = true,
                        settings = userSettings,
                        rateLimit = userSettings.rateLimit ?: state.rateLimit,
                    )
                }
            }
        }
    }

    private fun observeInstallEvents() {
        viewModelScope.launch {
            InstallEventBus.events.collect { event ->
                when (event) {
                    is InstallCallbackEvent.PendingUserAction -> {
                        _uiState.update { state ->
                            state.copy(
                                installStates = state.installStates + (event.repoFullName to InstallTaskState.Installing),
                            )
                        }
                        _effects.tryEmit(UiEffect.LaunchIntent(event.confirmationIntent))
                    }

                    is InstallCallbackEvent.Success -> {
                        _uiState.update { state ->
                            state.copy(
                                installStates = state.installStates - event.repoFullName,
                            )
                        }
                        val snapshot = if (!event.packageName.isNullOrBlank()) {
                            repository.recordResolvedLabPackage(event.repoFullName, event.packageName)
                        } else {
                            repository.recomputeInstalledStatus()
                        }
                        applySnapshot(snapshot)
                        _effects.tryEmit(UiEffect.ShowMessage("Installed ${event.repoFullName.substringAfterLast('/')}"))
                    }

                    is InstallCallbackEvent.Failure -> {
                        val isConflict = event.kind == InstallFailureKind.SIGNING_CONFLICT
                        _uiState.update { state ->
                            state.copy(
                                installStates = state.installStates + (
                                    event.repoFullName to InstallTaskState.Error(
                                        message = event.message,
                                        isSigningConflict = isConflict,
                                        conflictPackageName = event.packageName,
                                    )
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun bootstrapFromCacheAndRefresh() {
        viewModelScope.launch {
            val cached = repository.loadCachedSnapshot()
            applySnapshot(cached)

            val initialSettings = settingsStore.settingsFlow.first()
            _uiState.update { it.copy(settingsLoaded = true, settings = initialSettings) }

            if (initialSettings.hasUsername) {
                refreshDaily()
            }
        }
    }

    fun selectTab(tab: StoreTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun onResume() {
        val canInstall = apkInstaller.canRequestPackageInstalls()
        _uiState.update { it.copy(canRequestPackageInstalls = canInstall) }
        viewModelScope.launch {
            val updated = repository.recomputeInstalledStatus()
            applySnapshot(updated)
        }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    fun saveUsernameAndRefresh(username: String) {
        val trimmed = username.trim()
        if (trimmed.isBlank()) {
            _effects.tryEmit(UiEffect.ShowMessage("Please enter a GitHub username."))
            return
        }
        viewModelScope.launch {
            settingsStore.setGithubUsername(trimmed)
            val currentSelfRepo = _uiState.value.settings.effectiveSelfRepo
            refreshDailyInternal(trimmed, currentSelfRepo)
        }
    }

    fun saveSelfRepoOverride(repoSlug: String) {
        val trimmed = repoSlug.trim()
        if (trimmed.isNotEmpty() && !trimmed.contains("/")) {
            _effects.tryEmit(UiEffect.ShowMessage("Use owner/repo format (e.g. kozo-apps/KozoPlayStore)."))
            return
        }
        viewModelScope.launch {
            settingsStore.setSelfRepoOverride(trimmed)
            _effects.tryEmit(UiEffect.ShowMessage("Self-update repository saved."))
            val user = _uiState.value.settings.githubUsername
            if (user.isNotBlank()) {
                refreshDailyInternal(user, trimmed.ifBlank { _uiState.value.settings.effectiveSelfRepo })
            }
        }
    }

    fun refreshDaily() {
        val settings = _uiState.value.settings
        if (!settings.hasUsername) return
        viewModelScope.launch {
            refreshDailyInternal(settings.githubUsername, settings.effectiveSelfRepo)
        }
    }

    private suspend fun refreshDailyInternal(username: String, selfRepo: String) {
        if (_uiState.value.isRefreshingDaily) return
        _uiState.update { it.copy(isRefreshingDaily = true, bannerMessage = null) }
        try {
            val snapshot = repository.refreshDailyAndSelfUpdate(
                username = username,
                selfRepoSlug = selfRepo,
            )
            applySnapshot(snapshot)
        } finally {
            _uiState.update { it.copy(isRefreshingDaily = false) }
        }
    }

    fun scanLab() {
        val username = _uiState.value.settings.githubUsername
        if (username.isBlank()) {
            _effects.tryEmit(UiEffect.ShowMessage("Set a GitHub username first."))
            return
        }
        if (_uiState.value.isScanningLab) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanningLab = true,
                    labScanProgress = null,
                    bannerMessage = null,
                )
            }
            try {
                val snapshot = repository.scanLabRepos(username) { progress ->
                    _uiState.update { it.copy(labScanProgress = progress) }
                }
                applySnapshot(snapshot)
            } finally {
                _uiState.update { it.copy(isScanningLab = false, labScanProgress = null) }
            }
        }
    }

    fun installRelease(release: CachedAppRelease, knownPackageName: String?) {
        val key = release.repoFullName
        val currentTask = _uiState.value.installStates[key]
        if (currentTask is InstallTaskState.Downloading ||
            currentTask is InstallTaskState.Verifying ||
            currentTask is InstallTaskState.Installing
        ) {
            return
        }

        if (!apkInstaller.canRequestPackageInstalls()) {
            _uiState.update { state ->
                state.copy(
                    canRequestPackageInstalls = false,
                    installStates = state.installStates + (
                        key to InstallTaskState.Error(
                            message = "Allow \"Install unknown apps\" for KozoPlayStore to install APKs.",
                            requiresUnknownSourcesPermission = true,
                        )
                    ),
                )
            }
            openUnknownAppSourcesSettings()
            return
        }

        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    installStates = state.installStates + (
                        key to InstallTaskState.Downloading(DownloadProgress(0L, release.apkSizeBytes))
                    ),
                )
            }

            try {
                val downloadResult = apkDownloader.downloadAndVerify(
                    downloadUrl = release.apkDownloadUrl,
                    fileName = release.apkFileName,
                    expectedSha256 = release.meta?.sha256,
                    onProgress = { progress ->
                        _uiState.update { state ->
                            state.copy(
                                installStates = state.installStates + (key to InstallTaskState.Downloading(progress)),
                            )
                        }
                    },
                )

                when (downloadResult) {
                    is ApkDownloadResult.Sha256Mismatch -> {
                        _uiState.update { state ->
                            state.copy(
                                installStates = state.installStates + (
                                    key to InstallTaskState.Error(
                                        message = "SHA-256 verification failed and the file was deleted. " +
                                            "Expected ${downloadResult.expected.take(12)}…, " +
                                            "got ${downloadResult.actual.take(12)}….",
                                    )
                                ),
                            )
                        }
                    }

                    is ApkDownloadResult.NetworkError -> {
                        _uiState.update { state ->
                            state.copy(
                                installStates = state.installStates + (
                                    key to InstallTaskState.Error(message = downloadResult.message)
                                ),
                            )
                        }
                    }

                    is ApkDownloadResult.Success -> {
                        _uiState.update { state ->
                            state.copy(
                                installStates = state.installStates + (key to InstallTaskState.Verifying),
                            )
                        }
                        val resolvedPkg = release.meta?.packageName
                            ?: knownPackageName
                            ?: installedDetector.getPackageNameFromApk(downloadResult.apkFile.absolutePath)

                        _uiState.update { state ->
                            state.copy(
                                installStates = state.installStates + (key to InstallTaskState.Installing),
                            )
                        }

                        apkInstaller.commitInstallSession(
                            apkFile = downloadResult.apkFile,
                            repoFullName = release.repoFullName,
                            expectedPackageName = resolvedPkg,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { state ->
                    state.copy(
                        installStates = state.installStates + (
                            key to InstallTaskState.Error(
                                message = e.message ?: "Failed to start installation.",
                            )
                        ),
                    )
                }
            }
        }
    }

    fun openInstalledApp(packageName: String) {
        val intent = apkInstaller.createLaunchIntent(packageName)
        if (intent != null) {
            _effects.tryEmit(UiEffect.LaunchIntent(intent))
        } else {
            _effects.tryEmit(UiEffect.ShowMessage("This app has no launchable activity."))
        }
    }

    fun requestUninstall(packageName: String) {
        _effects.tryEmit(UiEffect.LaunchIntent(apkInstaller.createUninstallIntent(packageName)))
    }

    fun openUnknownAppSourcesSettings() {
        _effects.tryEmit(UiEffect.LaunchIntent(apkInstaller.createUnknownAppSourcesIntent()))
    }

    fun clearAllCaches() {
        viewModelScope.launch {
            apkDownloader.cleanupStaleApks(maxAgeMillis = 0L)
            val empty = repository.clearCache()
            applySnapshot(empty)
            _effects.tryEmit(UiEffect.ShowMessage("Cleared HTTP ETag cache and cached APK files."))
        }
    }

    private fun applySnapshot(snapshot: StoreSnapshot) {
        _uiState.update { state ->
            state.copy(
                dailyApps = snapshot.dailyApps,
                labRepos = snapshot.labRepos,
                labApps = snapshot.labApps,
                selfUpdate = snapshot.selfUpdate,
                rateLimit = snapshot.rateLimit ?: state.rateLimit,
                lastDailySyncEpochMillis = snapshot.lastDailySyncEpochMillis,
                lastLabScanEpochMillis = snapshot.lastLabScanEpochMillis,
                bannerMessage = snapshot.bannerMessage,
                isRateLimited = snapshot.isRateLimited,
            )
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return StoreViewModel(
                        settingsStore = container.settingsStore,
                        repository = container.repository,
                        apkDownloader = container.apkDownloader,
                        apkInstaller = container.apkInstaller,
                        installedDetector = container.installedDetector,
                    ) as T
                }
            }
    }
}
