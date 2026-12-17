package io.github.kozoapps.kozoplaystore.installer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Manages unknown-app-sources permission checks and standard user-confirmed
 * PackageInstaller session commits. Never requests or uses silent update privileges.
 */
class ApkInstaller(private val context: Context) {

    fun canRequestPackageInstalls(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun createUnknownAppSourcesIntent(): Intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}"),
    )

    fun createUninstallIntent(packageName: String): Intent = Intent(
        Intent.ACTION_DELETE,
        Uri.parse("package:$packageName"),
    )

    fun createLaunchIntent(packageName: String): Intent? =
        context.packageManager.getLaunchIntentForPackage(packageName)

    suspend fun commitInstallSession(
        apkFile: File,
        repoFullName: String,
        expectedPackageName: String?,
    ) = withContext(Dispatchers.IO) {
        if (!apkFile.isFile) {
            throw IOException("Downloaded APK file is missing.")
        }

        val packageInstaller = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(apkFile.length())
            if (!expectedPackageName.isNullOrBlank()) {
                setAppPackageName(expectedPackageName)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
        }

        val sessionId = packageInstaller.createSession(params)
        var committed = false
        try {
            packageInstaller.openSession(sessionId).use { session ->
                apkFile.inputStream().use { input ->
                    session.openWrite("base.apk", 0, apkFile.length()).use { output ->
                        input.copyTo(output, bufferSize = 16 * 1024)
                        session.fsync(output)
                    }
                }

                // Explicit Intent is required on Android 14+ when FLAG_MUTABLE is set.
                // FLAG_MUTABLE is required on Android 12+ (and enforced by Android 15+ targetSdk 35+)
                // because PackageInstaller fills EXTRA_STATUS / EXTRA_INTENT into the callback intent.
                val callbackIntent = Intent(context, InstallStatusReceiver::class.java).apply {
                    action = InstallStatusReceiver.ACTION_INSTALL_STATUS
                    putExtra(InstallStatusReceiver.EXTRA_REPO_FULL_NAME, repoFullName)
                    putExtra(InstallStatusReceiver.EXTRA_EXPECTED_PACKAGE_NAME, expectedPackageName)
                    putExtra(InstallStatusReceiver.EXTRA_APK_PATH, apkFile.absolutePath)
                }

                val pendingIntentFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        PendingIntent.FLAG_MUTABLE
                    } else {
                        0
                    }

                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callbackIntent,
                    pendingIntentFlags,
                )

                session.commit(pendingIntent.intentSender)
                committed = true
            }
        } catch (e: Exception) {
            if (!committed) {
                runCatching { packageInstaller.abandonSession(sessionId) }
                runCatching { apkFile.delete() }
            }
            throw e
        }
    }
}
