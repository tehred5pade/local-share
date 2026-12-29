package com.localshare.app.network

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.webkit.MimeTypeMap
import com.localshare.app.data.DeviceType
import com.localshare.app.data.FileKind
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Locale

object NetworkUtils {
    const val DISCOVERY_PORT = 45821
    const val TRANSFER_PORT = 45822
    const val MULTICAST_GROUP = "239.255.45.82"
    const val NSD_SERVICE_TYPE = "_localshare._tcp."

    private val videoExtensions = setOf(
        "mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "ts", "m2ts", "flv", "wmv", "mpg", "mpeg"
    )
    private val audioExtensions = setOf(
        "mp3", "flac", "wav", "aac", "m4a", "ogg", "opus", "wma", "amr", "mid", "midi"
    )
    private val imageExtensions = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif"
    )
    private val documentExtensions = setOf(
        "pdf", "txt", "md", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "json", "xml", "log"
    )
    private val archiveExtensions = setOf(
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz"
    )

    fun isTelevision(context: Context): Boolean {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val hasLeanback = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        val noTouch = !context.packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        return isTvMode || hasLeanback || noTouch
    }

    fun getDeviceType(context: Context): DeviceType {
        return if (isTelevision(context)) DeviceType.TV else DeviceType.PHONE
    }

    fun getLocalIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val candidates = mutableListOf<Pair<Int, String>>()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val name = iface.name.lowercase(Locale.US)
                val priority = when {
                    name.startsWith("wlan") || name.startsWith("wifi") -> 0
                    name.startsWith("eth") -> 1
                    name.startsWith("en") -> 2
                    name.startsWith("ap") -> 3
                    else -> 4
                }
                for (addr in iface.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        addr.hostAddress?.let { candidates.add(priority to it) }
                    }
                }
            }
            candidates.minByOrNull { it.first }?.second
        } catch (_: Exception) {
            null
        }
    }

    fun getBroadcastAddresses(): List<InetAddress> {
        val result = linkedSetOf<InetAddress>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (ifAddr in iface.interfaceAddresses) {
                    val broadcast = ifAddr.broadcast
                    if (broadcast is Inet4Address) {
                        result.add(broadcast)
                    }
                }
            }
        } catch (_: Exception) {
            // Fall through to universal broadcast & multicast
        }
        runCatching { result.add(InetAddress.getByName("255.255.255.255")) }
        runCatching { result.add(InetAddress.getByName(MULTICAST_GROUP)) }
        return result.toList()
    }

    fun getActiveMulticastInterfaces(): List<NetworkInterface> {
        return try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().filter { iface ->
                iface.isUp &&
                    !iface.isLoopback &&
                    iface.supportsMulticast() &&
                    iface.inetAddresses.toList().any { it is Inet4Address && !it.isLoopbackAddress }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun classifyFile(file: File): FileKind {
        if (file.isDirectory) return FileKind.FOLDER
        val ext = file.extension.lowercase(Locale.US)
        return when {
            ext == "apk" -> FileKind.APK
            ext in videoExtensions -> FileKind.VIDEO
            ext in audioExtensions -> FileKind.AUDIO
            ext in imageExtensions -> FileKind.IMAGE
            ext in documentExtensions -> FileKind.DOCUMENT
            ext in archiveExtensions -> FileKind.ARCHIVE
            else -> FileKind.OTHER
        }
    }

    fun getMimeType(file: File): String {
        val ext = file.extension.lowercase(Locale.US)
        if (ext == "apk") return "application/vnd.android.package-archive"
        val guessed = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        if (!guessed.isNullOrBlank()) return guessed
        return when (classifyFile(file)) {
            FileKind.VIDEO -> "video/*"
            FileKind.AUDIO -> "audio/*"
            FileKind.IMAGE -> "image/*"
            else -> "application/octet-stream"
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeed(bytesPerSecond: Long): String {
        if (bytesPerSecond <= 0L) return "0 B/s"
        return "${formatBytes(bytesPerSecond)}/s"
    }

    fun sanitizeRelativePath(rawPath: String): String {
        val normalized = rawPath.replace('\\', '/').trim('/')
        val safeSegments = normalized
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
        return if (safeSegments.isEmpty()) {
            "received_${System.currentTimeMillis()}"
        } else {
            safeSegments.joinToString("/")
        }
    }
}
