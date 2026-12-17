package io.github.kozoapps.kozoplaystore.installer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import java.io.File

/**
 * Receives PackageInstaller session status callbacks via an explicit mutable PendingIntent.
 * Handles STATUS_PENDING_USER_ACTION, STATUS_SUCCESS, STATUS_FAILURE_CONFLICT,
 * STATUS_FAILURE_INCOMPATIBLE, and general failures, cleaning up staged APK files.
 */
class InstallStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_STATUS) return

        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE,
        )
        val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val repoFullName = intent.getStringExtra(EXTRA_REPO_FULL_NAME).orEmpty()
        val packageName = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: intent.getStringExtra(EXTRA_EXPECTED_PACKAGE_NAME)?.takeIf { it.isNotBlank() }
        val apkPath = intent.getStringExtra(EXTRA_APK_PATH)

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = extractParcelableIntent(intent, Intent.EXTRA_INTENT)
                if (confirmIntent != null) {
                    val emitted = InstallEventBus.emit(
                        InstallCallbackEvent.PendingUserAction(
                            repoFullName = repoFullName,
                            packageName = packageName,
                            confirmationIntent = confirmIntent,
                        )
                    )
                    // Fallback: launch directly if no foreground collector consumed it.
                    if (!emitted) {
                        runCatching {
                            confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(confirmIntent)
                        }
                    }
                } else {
                    deleteStagedApk(apkPath)
                    InstallEventBus.emit(
                        InstallCallbackEvent.Failure(
                            repoFullName = repoFullName,
                            packageName = packageName,
                            kind = InstallFailureKind.UNKNOWN,
                            message = "Installer confirmation intent was missing.",
                        )
                    )
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                deleteStagedApk(apkPath)
                InstallEventBus.emit(
                    InstallCallbackEvent.Success(
                        repoFullName = repoFullName,
                        packageName = packageName,
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                deleteStagedApk(apkPath)
                InstallEventBus.emit(
                    InstallCallbackEvent.Failure(
                        repoFullName = repoFullName,
                        packageName = packageName,
                        kind = InstallFailureKind.SIGNING_CONFLICT,
                        message = "Signing-key conflict: an existing build (such as a debug APK) is signed with a different key. Uninstall the existing app once, then tap Retry.",
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                deleteStagedApk(apkPath)
                InstallEventBus.emit(
                    InstallCallbackEvent.Failure(
                        repoFullName = repoFullName,
                        packageName = packageName,
                        kind = InstallFailureKind.INCOMPATIBLE,
                        message = "This APK is incompatible with your device or Android version." +
                            statusMessage.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty(),
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                deleteStagedApk(apkPath)
                InstallEventBus.emit(
                    InstallCallbackEvent.Failure(
                        repoFullName = repoFullName,
                        packageName = packageName,
                        kind = InstallFailureKind.ABORTED,
                        message = "Installation was cancelled.",
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                deleteStagedApk(apkPath)
                InstallEventBus.emit(
                    InstallCallbackEvent.Failure(
                        repoFullName = repoFullName,
                        packageName = packageName,
                        kind = InstallFailureKind.STORAGE,
                        message = "Not enough storage space to install this app.",
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_INVALID -> {
                deleteStagedApk(apkPath)
                InstallEventBus.emit(
                    InstallCallbackEvent.Failure(
                        repoFullName = repoFullName,
                        packageName = packageName,
                        kind = InstallFailureKind.INVALID_APK,
                        message = "The downloaded APK package is invalid or corrupted.",
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                deleteStagedApk(apkPath)
                InstallEventBus.emit(
                    InstallCallbackEvent.Failure(
                        repoFullName = repoFullName,
                        packageName = packageName,
                        kind = InstallFailureKind.BLOCKED,
                        message = "Installation was blocked by system policy or Play Protect.",
                    )
                )
            }

            else -> {
                deleteStagedApk(apkPath)
                InstallEventBus.emit(
                    InstallCallbackEvent.Failure(
                        repoFullName = repoFullName,
                        packageName = packageName,
                        kind = InstallFailureKind.UNKNOWN,
                        message = statusMessage.ifBlank { "Installation failed (status code $status)." },
                    )
                )
            }
        }
    }

    private fun deleteStagedApk(apkPath: String?) {
        if (!apkPath.isNullOrBlank()) {
            runCatching { File(apkPath).delete() }
        }
    }

    private fun extractParcelableIntent(source: Intent, key: String): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            source.getParcelableExtra(key, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            source.getParcelableExtra(key)
        }
    }

    companion object {
        const val ACTION_INSTALL_STATUS =
            "io.github.kozoapps.kozoplaystore.action.PACKAGE_INSTALL_STATUS"
        const val EXTRA_REPO_FULL_NAME = "extra_repo_full_name"
        const val EXTRA_EXPECTED_PACKAGE_NAME = "extra_expected_package_name"
        const val EXTRA_APK_PATH = "extra_apk_path"
    }
}
