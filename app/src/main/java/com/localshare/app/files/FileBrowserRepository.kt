package com.localshare.app.files

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.localshare.app.data.FileItem
import com.localshare.app.data.FileKind
import com.localshare.app.data.QuickFolder
import com.localshare.app.network.NetworkUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class FileBrowserRepository(private val context: Context) {

    fun getExternalRootDir(): File {
        return Environment.getExternalStorageDirectory()
    }

    fun getDownloadsDir(): File {
        return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    }

    fun getReceivedDir(): File {
        val publicTarget = File(getDownloadsDir(), "LocalShare")
        if (publicTarget.exists() || publicTarget.mkdirs()) {
            if (publicTarget.canWrite()) return publicTarget
        }
        val appFallback = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
            "LocalShare"
        )
        appFallback.mkdirs()
        return appFallback
    }

    fun notifyMediaScanner(file: File) {
        runCatching {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(file.absolutePath),
                arrayOf(NetworkUtils.getMimeType(file)),
                null
            )
        }
    }

    suspend fun listDirectory(dir: File, showHidden: Boolean = false): List<FileItem> =
        withContext(Dispatchers.IO) {
            val raw = dir.listFiles().orEmpty()
            raw.asSequence()
                .filter { showHidden || !it.name.startsWith(".") }
                .map { file ->
                    val isDir = file.isDirectory
                    val children = if (isDir) {
                        runCatching { file.list()?.size ?: 0 }.getOrDefault(0)
                    } else 0
                    FileItem(
                        file = file,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else file.length(),
                        lastModifiedMs = file.lastModified(),
                        childCount = children,
                        kind = NetworkUtils.classifyFile(file)
                    )
                }
                .sortedWith(
                    compareBy<FileItem>({ !it.isDirectory }, { it.name.lowercase() })
                )
                .toList()
        }

    suspend fun loadQuickCategory(category: QuickFolder): Pair<File, List<FileItem>> =
        withContext(Dispatchers.IO) {
            when (category) {
                QuickFolder.RECEIVED -> {
                    val dir = getReceivedDir()
                    dir to listDirectory(dir)
                }
                QuickFolder.INTERNAL -> {
                    val dir = getExternalRootDir()
                    dir to listDirectory(dir)
                }
                QuickFolder.DOWNLOADS -> {
                    val dir = getDownloadsDir()
                    dir to listDirectory(dir)
                }
                QuickFolder.VIDEOS -> {
                    val root = getExternalRootDir()
                    root to scanByKind(FileKind.VIDEO)
                }
                QuickFolder.AUDIO -> {
                    val root = getExternalRootDir()
                    root to scanByKind(FileKind.AUDIO)
                }
                QuickFolder.APKS -> {
                    val root = getExternalRootDir()
                    root to scanByKind(FileKind.APK)
                }
            }
        }

    private fun scanByKind(kind: FileKind): List<FileItem> {
        val found = linkedMapOf<String, FileItem>()

        // 1. Query MediaStore for videos & audio (fast and works even with scoped media permissions)
        if (kind == FileKind.VIDEO || kind == FileKind.AUDIO) {
            val collection = if (kind == FileKind.VIDEO) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }
            val projection = arrayOf(MediaStore.MediaColumns.DATA)
            runCatching {
                context.contentResolver.query(
                    collection,
                    projection,
                    null,
                    null,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    if (dataCol >= 0) {
                        while (cursor.moveToNext() && found.size < 400) {
                            val path = cursor.getString(dataCol) ?: continue
                            val file = File(path)
                            if (file.exists() && file.isFile) {
                                found[file.absolutePath] = FileItem(
                                    file = file,
                                    isDirectory = false,
                                    sizeBytes = file.length(),
                                    lastModifiedMs = file.lastModified(),
                                    kind = kind
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Walk key storage folders (Download/LocalShare, Downloads, Movies, Music, DCIM, Documents)
        val scanRoots = listOf(
            getReceivedDir(),
            getDownloadsDir(),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PODCASTS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            getExternalRootDir()
        ).distinctBy { it.absolutePath }

        for (root in scanRoots) {
            if (!root.exists() || !root.isDirectory) continue
            walkFiles(root, depth = 0, maxDepth = if (root == getExternalRootDir()) 2 else 5) { file ->
                if (found.size >= 500) return@walkFiles
                if (NetworkUtils.classifyFile(file) == kind) {
                    found.putIfAbsent(
                        file.absolutePath,
                        FileItem(
                            file = file,
                            isDirectory = false,
                            sizeBytes = file.length(),
                            lastModifiedMs = file.lastModified(),
                            kind = kind
                        )
                    )
                }
            }
        }

        return found.values.sortedByDescending { it.lastModifiedMs }
    }

    private fun walkFiles(dir: File, depth: Int, maxDepth: Int, onFile: (File) -> Unit) {
        if (depth > maxDepth) return
        val name = dir.name
        if (name.startsWith(".") || name == "Android") return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                walkFiles(child, depth + 1, maxDepth, onFile)
            } else if (child.isFile) {
                onFile(child)
            }
        }
    }

    suspend fun getSiblingMediaFiles(file: File, kind: FileKind): List<File> =
        withContext(Dispatchers.IO) {
            val parent = file.parentFile ?: return@withContext listOf(file)
            val siblings = parent.listFiles()
                ?.filter { it.isFile && NetworkUtils.classifyFile(it) == kind }
                ?.sortedBy { it.name.lowercase() }
                .orEmpty()
            if (siblings.any { it.absolutePath == file.absolutePath }) siblings else listOf(file)
        }

    suspend fun deleteItem(file: File): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            if (file.isDirectory) file.deleteRecursively() else file.delete()
        }.getOrDefault(false)
    }

    /**
     * Copies content:// URIs received via Android Share intents or SAF picker into a local
     * cache staging directory so our transfer engine can stream them cleanly.
     */
    suspend fun materializeUrisToCache(uris: List<Uri>): List<File> = withContext(Dispatchers.IO) {
        val stagingDir = File(context.cacheDir, "shared_staging").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val result = mutableListOf<File>()
        for (uri in uris) {
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                val direct = File(uri.path!!)
                if (direct.exists()) {
                    result.add(direct)
                    continue
                }
            }
            val displayName = queryDisplayName(uri) ?: "shared_${System.currentTimeMillis()}"
            val outFile = File(stagingDir, displayName.replace('/', '_'))
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
                if (outFile.exists() && outFile.length() >= 0L) {
                    result.add(outFile)
                }
            }
        }
        result
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }
}
