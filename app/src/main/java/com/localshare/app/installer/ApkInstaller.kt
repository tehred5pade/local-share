package com.localshare.app.installer

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import com.localshare.app.data.ApkInfo
import com.localshare.app.files.StoragePermissions
import java.io.File

sealed class ApkInstallResult {
    data object LaunchedInstaller : ApkInstallResult()
    data object NeedsInstallPermission : ApkInstallResult()
    data class Error(val message: String) : ApkInstallResult()
}

object ApkInstaller {

    fun inspectApk(context: Context, file: File): ApkInfo {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    file.absolutePath,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(file.absolutePath, 0)
            }
        }.getOrNull()

        val appLabel = pkgInfo?.applicationInfo?.let { appInfo ->
            appInfo.sourceDir = file.absolutePath
            appInfo.publicSourceDir = file.absolutePath
            runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrNull()
        } ?: file.nameWithoutExtension

        return ApkInfo(
            file = file,
            appName = appLabel,
            packageName = pkgInfo?.packageName ?: "Unknown package",
            versionName = pkgInfo?.versionName ?: "Unknown",
            sizeBytes = file.length()
        )
    }

    fun installApk(context: Context, apkFile: File): ApkInstallResult {
        if (!apkFile.exists() || !apkFile.isFile) {
            return ApkInstallResult.Error("APK file no longer exists: ${apkFile.name}")
        }
        if (!StoragePermissions.canInstallPackages(context)) {
            return ApkInstallResult.NeedsInstallPermission
        }
        return try {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ApkInstallResult.LaunchedInstaller
        } catch (e: Exception) {
            ApkInstallResult.Error(e.message ?: "Unable to launch Android package installer")
        }
    }

    fun openFileWithExternalApp(context: Context, file: File, mimeType: String): Boolean {
        return try {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
