package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import com.example.data.api.NetworkClient
import com.example.data.api.StreamCandidate
import com.example.data.model.AppSettingsState
import com.example.data.model.DownloadStorageType
import com.example.data.model.DownloadedSong
import com.example.data.model.LyricLine
import com.example.data.model.LyricsResult
import com.example.data.model.Song
import com.example.data.model.StorageVolumeOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.OutputStream
import java.util.Locale

object SongDownloader {
    private const val DOWNLOAD_SUBDIR = "KishanfyDownloads"

    fun inspectAvailableStorages(
        context: Context,
        settings: AppSettingsState,
    ): List<StorageVolumeOption> {
        val externalMusicDirs = runCatching {
            ContextCompat.getExternalFilesDirs(context, Environment.DIRECTORY_MUSIC)
        }.getOrDefault(emptyArray()).toList()

        val internalPrimary = externalMusicDirs.firstOrNull()?.let { File(it, DOWNLOAD_SUBDIR) }
            ?: File(context.filesDir, DOWNLOAD_SUBDIR)
        val internalFree = safeAvailableBytes(internalPrimary)

        val sdCardDir = externalMusicDirs.drop(1).firstOrNull { dir ->
            dir != null && runCatching {
                Environment.getExternalStorageState(dir) == Environment.MEDIA_MOUNTED
            }.getOrDefault(false)
        }?.let { File(it, DOWNLOAD_SUBDIR) }

        val customConfigured = settings.customTreeUri.isNotBlank() && isTreeUriWritable(context, settings.customTreeUri)

        return listOf(
            StorageVolumeOption(
                type = DownloadStorageType.INTERNAL,
                label = "Internal Storage",
                pathLabel = "Phone / Android / KishanfyDownloads",
                freeBytes = internalFree,
                available = true,
                rootDir = internalPrimary,
            ),
            StorageVolumeOption(
                type = DownloadStorageType.SD_CARD,
                label = "SD Card",
                pathLabel = if (sdCardDir != null) {
                    "SD Card / Android / KishanfyDownloads"
                } else {
                    "No removable SD card detected"
                },
                freeBytes = sdCardDir?.let { safeAvailableBytes(it) } ?: 0L,
                available = sdCardDir != null,
                rootDir = sdCardDir,
            ),
            StorageVolumeOption(
                type = DownloadStorageType.CUSTOM_FOLDER,
                label = "Custom Folder (Phone or SD)",
                pathLabel = when {
                    customConfigured && settings.customFolderLabel.isNotBlank() -> settings.customFolderLabel
                    customConfigured -> settings.customTreeUri
                    else -> "Pick Music/Download folder"
                },
                freeBytes = if (customConfigured) internalFree else 0L,
                available = customConfigured,
                rootDir = null,
            ),
        )
    }

    fun selectPreferredDownloadCandidates(
        candidates: List<StreamCandidate>,
        preferredKbps: Int,
    ): List<StreamCandidate> {
        if (candidates.size <= 1) return candidates
        val tag = "_${preferredKbps}."
        val exact = candidates.filter { it.url.contains(tag) }
        val others = candidates.filterNot { it.url.contains(tag) }
        return exact + others
    }

    suspend fun downloadSongWithLyrics(
        context: Context,
        song: Song,
        candidates: List<StreamCandidate>,
        lyrics: LyricsResult,
        settings: AppSettingsState,
        onProgress: (Float) -> Unit,
    ): Result<DownloadedSong> = withContext(Dispatchers.IO) {
        val ordered = selectPreferredDownloadCandidates(candidates, settings.downloadQualityKbps)
            .filter { it.url.isNotBlank() && !it.url.startsWith("file://") && !it.url.startsWith("content://") }
        if (ordered.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("No downloadable audio stream found"))
        }

        val safeBaseName = sanitizeFileName("${song.title} - ${song.artist}".take(72), fallback = song.id)
        val storages = inspectAvailableStorages(context, settings)
        val targetType = when (settings.storageType) {
            DownloadStorageType.SD_CARD -> {
                if (storages.firstOrNull { it.type == DownloadStorageType.SD_CARD }?.available == true) {
                    DownloadStorageType.SD_CARD
                } else {
                    DownloadStorageType.INTERNAL
                }
            }
            DownloadStorageType.CUSTOM_FOLDER -> {
                if (settings.customTreeUri.isNotBlank() && isTreeUriWritable(context, settings.customTreeUri)) {
                    DownloadStorageType.CUSTOM_FOLDER
                } else {
                    DownloadStorageType.INTERNAL
                }
            }
            DownloadStorageType.INTERNAL -> DownloadStorageType.INTERNAL
        }

        var lastError: Throwable? = null
        for (candidate in ordered) {
            val attempt = runCatching {
                val ext = inferAudioExtension(candidate.url)
                val audioFileName = "${safeBaseName}_${song.id.take(10)}.$ext"
                val mimeType = if (ext == "mp3") "audio/mpeg" else "audio/mp4"

                val reqBuilder = Request.Builder().url(candidate.url).get()
                if (!candidate.userAgent.isNullOrBlank()) {
                    reqBuilder.header("User-Agent", candidate.userAgent)
                }

                val response = NetworkClient.okHttp.newCall(reqBuilder.build()).execute()
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        error("HTTP ${resp.code}")
                    }
                    val body = resp.body ?: error("Empty stream")
                    val totalBytes = body.contentLength()
                    var downloadedBytes = 0L

                    val savedAudioPath = if (targetType == DownloadStorageType.CUSTOM_FOLDER) {
                        val treeUri = Uri.parse(settings.customTreeUri)
                        val createdUri = createSafDocument(context, treeUri, mimeType, audioFileName)
                            ?: error("Unable to create file in selected folder")
                        try {
                            context.contentResolver.openOutputStream(createdUri, "w")?.use { out ->
                                downloadedBytes = copyStreamWithProgress(body.byteStream(), out, totalBytes, onProgress)
                            } ?: error("Cannot write to folder")
                        } catch (t: Throwable) {
                            runCatching { DocumentsContract.deleteDocument(context.contentResolver, createdUri) }
                            throw t
                        }
                        createdUri.toString()
                    } else {
                        val dir = storages.firstOrNull { it.type == targetType }?.rootDir
                            ?: File(context.filesDir, DOWNLOAD_SUBDIR)
                        if (!dir.exists()) dir.mkdirs()
                        val audioFile = File(dir, audioFileName)
                        val tempFile = File(dir, "$audioFileName.part")
                        try {
                            tempFile.outputStream().use { out ->
                                downloadedBytes = copyStreamWithProgress(body.byteStream(), out, totalBytes, onProgress)
                            }
                            if (audioFile.exists()) audioFile.delete()
                            if (!tempFile.renameTo(audioFile)) {
                                tempFile.copyTo(audioFile, overwrite = true)
                                tempFile.delete()
                            }
                        } catch (t: Throwable) {
                            runCatching { tempFile.delete() }
                            throw t
                        }
                        audioFile.absolutePath
                    }

                    val lyricsPath = if (settings.autoDownloadLyrics && lyrics.hasAnyLyrics) {
                        saveLyricsFile(
                            context = context,
                            targetType = targetType,
                            storages = storages,
                            customTreeUri = settings.customTreeUri,
                            baseName = "${safeBaseName}_${song.id.take(10)}",
                            lyrics = lyrics,
                        ).orEmpty()
                    } else {
                        ""
                    }

                    onProgress(1f)
                    DownloadedSong(
                        song = song,
                        localAudioPath = savedAudioPath,
                        localLyricsPath = lyricsPath,
                        syncedLines = if (settings.autoDownloadLyrics) lyrics.syncedLines else emptyList(),
                        plainLyrics = if (settings.autoDownloadLyrics) lyrics.plainLyrics else null,
                        fileSizeBytes = downloadedBytes,
                        storageType = targetType,
                        downloadedAtMs = System.currentTimeMillis(),
                    )
                }
            }
            if (attempt.isSuccess) {
                return@withContext attempt
            } else {
                lastError = attempt.exceptionOrNull()
            }
        }
        Result.failure(lastError ?: IllegalStateException("Download failed"))
    }

    private fun saveLyricsFile(
        context: Context,
        targetType: DownloadStorageType,
        storages: List<StorageVolumeOption>,
        customTreeUri: String,
        baseName: String,
        lyrics: LyricsResult,
    ): String? {
        val (ext, content) = formatLyricsPayload(lyrics) ?: return null
        val fileName = "$baseName.$ext"
        return runCatching {
            if (targetType == DownloadStorageType.CUSTOM_FOLDER && customTreeUri.isNotBlank()) {
                val created = createSafDocument(context, Uri.parse(customTreeUri), "text/plain", fileName)
                    ?: return null
                context.contentResolver.openOutputStream(created, "w")?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
                created.toString()
            } else {
                val dir = storages.firstOrNull { it.type == targetType }?.rootDir
                    ?: File(context.filesDir, DOWNLOAD_SUBDIR)
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, fileName)
                file.writeText(content, Charsets.UTF_8)
                file.absolutePath
            }
        }.getOrNull()
    }

    fun formatLyricsPayload(lyrics: LyricsResult): Pair<String, String>? {
        if (lyrics.syncedLines.isNotEmpty()) {
            val lrc = buildString {
                for (line in lyrics.syncedLines) {
                    val totalMs = line.timeMs.coerceAtLeast(0L)
                    val minutes = totalMs / 60_000L
                    val seconds = (totalMs % 60_000L) / 1000L
                    val centis = (totalMs % 1000L) / 10L
                    append(String.format(Locale.US, "[%02d:%02d.%02d]%s\n", minutes, seconds, centis, line.text))
                }
            }
            return "lrc" to lrc
        }
        val plain = lyrics.plainLyrics?.trim().orEmpty()
        if (plain.isNotBlank()) {
            return "txt" to plain
        }
        return null
    }

    fun isPlayableUriReachable(context: Context, pathOrUri: String): Boolean {
        if (pathOrUri.isBlank()) return false
        return if (pathOrUri.startsWith("content://")) {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(pathOrUri), "r")?.use { true } ?: false
            }.getOrDefault(false)
        } else {
            val filePath = if (pathOrUri.startsWith("file://")) {
                Uri.parse(pathOrUri).path.orEmpty()
            } else {
                pathOrUri
            }
            filePath.isNotBlank() && File(filePath).let { it.exists() && it.length() > 0L }
        }
    }

    fun toPlayableUriString(pathOrUri: String): String {
        if (pathOrUri.startsWith("content://") || pathOrUri.startsWith("file://")) return pathOrUri
        return Uri.fromFile(File(pathOrUri)).toString()
    }

    fun deleteDownloadedSong(context: Context, downloaded: DownloadedSong) {
        deleteTarget(context, downloaded.localAudioPath)
        if (downloaded.localLyricsPath.isNotBlank()) {
            deleteTarget(context, downloaded.localLyricsPath)
        }
    }

    private fun deleteTarget(context: Context, pathOrUri: String) {
        if (pathOrUri.isBlank()) return
        runCatching {
            if (pathOrUri.startsWith("content://")) {
                DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(pathOrUri))
            } else {
                File(pathOrUri).delete()
            }
        }
    }

    private fun isTreeUriWritable(context: Context, treeUriStr: String): Boolean {
        return runCatching {
            val uri = Uri.parse(treeUriStr)
            val docId = DocumentsContract.getTreeDocumentId(uri)
            DocumentsContract.buildDocumentUriUsingTree(uri, docId) != null
        }.getOrDefault(false)
    }

    private fun createSafDocument(
        context: Context,
        treeUri: Uri,
        mimeType: String,
        displayName: String,
    ): Uri? {
        val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        return DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            mimeType,
            displayName,
        )
    }

    private fun copyStreamWithProgress(
        input: java.io.InputStream,
        output: OutputStream,
        totalBytes: Long,
        onProgress: (Float) -> Unit,
    ): Long {
        val buffer = ByteArray(16 * 1024)
        var copied = 0L
        var lastReported = -1f
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
            copied += read
            if (totalBytes > 0L) {
                val frac = (copied.toFloat() / totalBytes.toFloat()).coerceIn(0.02f, 0.96f)
                if (frac - lastReported >= 0.04f) {
                    lastReported = frac
                    onProgress(frac)
                }
            } else if (lastReported < 0f) {
                lastReported = 0.2f
                onProgress(0.2f)
            }
        }
        output.flush()
        return copied
    }

    private fun safeAvailableBytes(dir: File): Long {
        return runCatching {
            if (!dir.exists()) dir.mkdirs()
            val probe = if (dir.exists()) dir else dir.parentFile ?: return@runCatching 0L
            StatFs(probe.absolutePath).availableBytes
        }.getOrDefault(0L)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.1f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        }
    }

    private fun sanitizeFileName(raw: String, fallback: String): String {
        val cleaned = raw
            .replace(Regex("""[\\/:*?"<>|]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return cleaned.ifBlank { fallback }
    }

    private fun inferAudioExtension(url: String): String {
        val lower = url.lowercase(Locale.US)
        return when {
            lower.contains(".mp3") -> "mp3"
            lower.contains(".m4a") -> "m4a"
            lower.contains(".aac") -> "aac"
            else -> "mp4"
        }
    }
}
