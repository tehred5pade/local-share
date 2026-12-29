package com.localshare.app.updater

import android.content.Context
import com.localshare.app.BuildConfig
import com.localshare.app.data.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

@Serializable
private data class GitHubReleaseResponse(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubReleaseAsset> = emptyList()
)

@Serializable
private data class GitHubReleaseAsset(
    val name: String = "",
    val size: Long = 0L,
    @SerialName("browser_download_url") val browserDownloadUrl: String = ""
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val update: UpdateInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersion: String) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

object GitHubUpdater {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun latestReleaseApiUrl(
        owner: String = BuildConfig.GITHUB_OWNER,
        repo: String = BuildConfig.GITHUB_REPO
    ): String = "https://api.github.com/repos/$owner/$repo/releases/latest"

    /**
     * Compares two semantic version strings (e.g. "v1.0.2" vs "1.0.0").
     * Returns > 0 if [remote] is newer than [current].
     */
    fun compareVersions(remote: String, current: String): Int {
        val rParts = parseVersionParts(remote)
        val cParts = parseVersionParts(current)
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val cv = cParts.getOrElse(i) { 0 }
            if (rv != cv) return rv.compareTo(cv)
        }
        return 0
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        return cleaned.split('.').map { segment ->
            segment.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }
    }

    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME,
        owner: String = BuildConfig.GITHUB_OWNER,
        repo: String = BuildConfig.GITHUB_REPO
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val url = URL(latestReleaseApiUrl(owner, repo))
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "LocalShare-Android/$currentVersion")
            }

            val code = conn.responseCode
            if (code == 404) {
                return@withContext UpdateCheckResult.UpToDate(currentVersion)
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Error("GitHub returned HTTP $code")
            }

            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            val release = json.decodeFromString<GitHubReleaseResponse>(body)
            val remoteVersion = release.tagName.removePrefix("v").removePrefix("V").ifBlank { release.name }
            val apkAsset = release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank()
            }

            if (remoteVersion.isBlank() || compareVersions(remoteVersion, currentVersion) <= 0) {
                return@withContext UpdateCheckResult.UpToDate(currentVersion)
            }

            if (apkAsset == null) {
                return@withContext UpdateCheckResult.Error("Release ${release.tagName} has no APK asset attached")
            }

            UpdateCheckResult.UpdateAvailable(
                UpdateInfo(
                    versionName = remoteVersion,
                    tagName = release.tagName,
                    releaseNotes = release.body.ifBlank { "Bug fixes and improvements." },
                    apkDownloadUrl = apkAsset.browserDownloadUrl,
                    apkAssetName = apkAsset.name,
                    apkSizeBytes = apkAsset.size,
                    htmlUrl = release.htmlUrl
                )
            )
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.message ?: "Could not reach GitHub Releases")
        }
    }

    suspend fun downloadUpdateApk(
        context: Context,
        update: UpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Clean previous update APKs
            updatesDir.listFiles()?.forEach { it.delete() }

            val targetFile = File(updatesDir, update.apkAssetName.ifBlank { "LocalShare-${update.versionName}.apk" })
            val conn = openFollowingRedirects(update.apkDownloadUrl)
            val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: update.apkSizeBytes

            BufferedInputStream(conn.inputStream, 64 * 1024).use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var downloaded = 0L
                    var lastReport = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastReport >= 120L) {
                            lastReport = now
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                    onProgress(downloaded, totalBytes.coerceAtLeast(downloaded))
                }
            }
            conn.disconnect()
            targetFile
        }
    }

    private fun openFollowingRedirects(urlStr: String, redirectsLeft: Int = 5): HttpURLConnection {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "LocalShare-Android/${BuildConfig.VERSION_NAME}")
        }
        val code = conn.responseCode
        if (code in listOf(301, 302, 303, 307, 308) && redirectsLeft > 0) {
            val location = conn.getHeaderField("Location")
            conn.disconnect()
            if (!location.isNullOrBlank()) {
                return openFollowingRedirects(location, redirectsLeft - 1)
            }
        }
        if (code !in 200..299) {
            conn.disconnect()
            throw IllegalStateException("Download failed with HTTP $code")
        }
        return conn
    }
}
