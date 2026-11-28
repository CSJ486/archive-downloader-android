package com.example.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.Locale

enum class StorageLocationType {
    PUBLIC_DOWNLOADS,
    INTERNAL_STORAGE,
    EXTERNAL_STORAGE,
    SD_CARD,
    CUSTOM_FOLDER
}

data class DownloadLocationOption(
    val id: String,
    val type: StorageLocationType,
    val title: String,
    val subtitle: String,
    val pathOrUri: String,
    val availableBytes: Long? = null,
    val isAvailable: Boolean = true
)

object DownloadStorageManager {

    private const val PREFS_NAME = "archive_downloader_prefs"
    private const val KEY_SELECTED_ID = "selected_storage_id"
    private const val KEY_SELECTED_TYPE = "selected_storage_type"
    private const val KEY_SELECTED_PATH = "selected_storage_path"
    private const val KEY_SELECTED_LABEL = "selected_storage_label"
    private const val KEY_CUSTOM_TREE_URI = "custom_saf_tree_uri"

    fun getAvailableLocations(context: Context): List<DownloadLocationOption> {
        val options = mutableListOf<DownloadLocationOption>()

        // 1. Public Downloads (MediaStore on Android 10+, public Downloads dir on < 10)
        val publicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        options.add(
            DownloadLocationOption(
                id = "public_downloads",
                type = StorageLocationType.PUBLIC_DOWNLOADS,
                title = "Device Downloads",
                subtitle = "Public Downloads/ArchiveDownloader",
                pathOrUri = publicDir?.absolutePath ?: "Downloads/ArchiveDownloader",
                availableBytes = getAvailableBytes(publicDir ?: context.filesDir),
                isAvailable = true
            )
        )

        // 2. Internal Device Storage (App private filesDir)
        val internalDir = File(context.filesDir, "ArchiveDownloads")
        options.add(
            DownloadLocationOption(
                id = "internal_storage",
                type = StorageLocationType.INTERNAL_STORAGE,
                title = "Internal Storage",
                subtitle = "App private device storage",
                pathOrUri = internalDir.absolutePath,
                availableBytes = getAvailableBytes(context.filesDir),
                isAvailable = true
            )
        )

        // 3. External Shared Storage & 4. Removable SD Card / USB Storage
        val externalDirs = context.getExternalFilesDirs(Environment.DIRECTORY_DOWNLOADS)
        val primaryExternal = externalDirs.firstOrNull()
        if (primaryExternal != null) {
            options.add(
                DownloadLocationOption(
                    id = "external_storage",
                    type = StorageLocationType.EXTERNAL_STORAGE,
                    title = "Shared Storage (App Folder)",
                    subtitle = "Android/data/.../Downloads",
                    pathOrUri = primaryExternal.absolutePath,
                    availableBytes = getAvailableBytes(primaryExternal),
                    isAvailable = Environment.getExternalStorageState(primaryExternal) == Environment.MEDIA_MOUNTED
                )
            )
        }

        val removableCards = externalDirs.drop(1).filterNotNull().filter { dir ->
            try {
                Environment.isExternalStorageRemovable(dir) &&
                    Environment.getExternalStorageState(dir) == Environment.MEDIA_MOUNTED
            } catch (_: Exception) {
                false
            }
        }

        if (removableCards.isNotEmpty()) {
            removableCards.forEachIndexed { idx, sdDir ->
                val suffix = if (removableCards.size > 1) " ${idx + 1}" else ""
                options.add(
                    DownloadLocationOption(
                        id = "sd_card_$idx",
                        type = StorageLocationType.SD_CARD,
                        title = "SD Card$suffix",
                        subtitle = "Removable storage (${sdDir.absolutePath.substringAfter("/storage/").substringBefore("/")})",
                        pathOrUri = sdDir.absolutePath,
                        availableBytes = getAvailableBytes(sdDir),
                        isAvailable = true
                    )
                )
            }
        } else {
            options.add(
                DownloadLocationOption(
                    id = "sd_card_unavailable",
                    type = StorageLocationType.SD_CARD,
                    title = "SD Card",
                    subtitle = "No mounted SD card detected — use Custom Folder if needed",
                    pathOrUri = "",
                    availableBytes = null,
                    isAvailable = false
                )
            )
        }

        // 5. Custom Folder via Storage Access Framework (SAF)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val customUriStr = prefs.getString(KEY_CUSTOM_TREE_URI, null)
        val customLabel = if (!customUriStr.isNullOrBlank()) {
            val parsed = Uri.parse(customUriStr)
            val decoded = Uri.decode(parsed.lastPathSegment ?: customUriStr)
            "Selected: ${decoded.substringAfterLast(':').ifBlank { decoded }}"
        } else {
            "Pick any folder on Device, SD Card, or Drive"
        }

        options.add(
            DownloadLocationOption(
                id = "custom_folder",
                type = StorageLocationType.CUSTOM_FOLDER,
                title = "Custom Folder (SAF)",
                subtitle = customLabel,
                pathOrUri = customUriStr ?: "",
                availableBytes = null,
                isAvailable = true
            )
        )

        return options
    }

    fun getSelectedLocation(context: Context): DownloadLocationOption {
        val available = getAvailableLocations(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedId = prefs.getString(KEY_SELECTED_ID, "public_downloads")
        return available.firstOrNull { it.id == savedId && it.isAvailable }
            ?: available.first()
    }

    fun saveSelection(context: Context, option: DownloadLocationOption) {
        if (!option.isAvailable) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_SELECTED_ID, option.id)
            .putString(KEY_SELECTED_TYPE, option.type.name)
            .putString(KEY_SELECTED_PATH, option.pathOrUri)
            .putString(KEY_SELECTED_LABEL, option.title)
            .apply()
    }

    fun saveCustomTreeUri(context: Context, treeUri: Uri): DownloadLocationOption {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_CUSTOM_TREE_URI, treeUri.toString())
            .apply()
        val option = getAvailableLocations(context).first { it.type == StorageLocationType.CUSTOM_FOLDER }
        saveSelection(context, option)
        return option
    }

    suspend fun exportFileToLocation(
        context: Context,
        sourceFile: File,
        desiredFileName: String,
        locationType: StorageLocationType,
        locationPathOrUri: String,
        subFolderName: String = "ArchiveDownloader"
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanName = desiredFileName.substringAfterLast('/').ifBlank { sourceFile.name }
            val mimeType = guessMimeType(cleanName)

            when (locationType) {
                StorageLocationType.PUBLIC_DOWNLOADS -> {
                    exportToPublicDownloads(context, sourceFile, cleanName, mimeType, subFolderName)
                }

                StorageLocationType.INTERNAL_STORAGE -> {
                    val targetDir = File(context.filesDir, "ArchiveDownloads").apply { mkdirs() }
                    val targetFile = resolveUniqueFile(targetDir, cleanName)
                    sourceFile.copyTo(targetFile, overwrite = true)
                    Result.success(targetFile.absolutePath)
                }

                StorageLocationType.EXTERNAL_STORAGE, StorageLocationType.SD_CARD -> {
                    val baseDir = if (locationPathOrUri.isNotBlank()) {
                        File(locationPathOrUri)
                    } else {
                        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                            ?: File(context.filesDir, "ArchiveDownloads")
                    }
                    val targetDir = File(baseDir, subFolderName).apply { mkdirs() }
                    val targetFile = resolveUniqueFile(targetDir, cleanName)
                    sourceFile.copyTo(targetFile, overwrite = true)
                    Result.success(targetFile.absolutePath)
                }

                StorageLocationType.CUSTOM_FOLDER -> {
                    if (locationPathOrUri.isBlank()) {
                        // Fallback cleanly to Public Downloads if no SAF folder was picked yet
                        return@withContext exportToPublicDownloads(context, sourceFile, cleanName, mimeType, subFolderName)
                    }
                    val treeUri = Uri.parse(locationPathOrUri)
                    val docId = DocumentsContract.getTreeDocumentId(treeUri)
                    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val createdUri = DocumentsContract.createDocument(
                        context.contentResolver,
                        parentDocUri,
                        mimeType,
                        cleanName
                    ) ?: return@withContext Result.failure(Exception("Could not create document in selected folder"))

                    context.contentResolver.openOutputStream(createdUri)?.use { output ->
                        FileInputStream(sourceFile).use { input ->
                            input.copyTo(output)
                        }
                    } ?: return@withContext Result.failure(Exception("Could not open output stream for selected folder"))

                    Result.success("Custom Folder/$cleanName")
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun exportToPublicDownloads(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String,
        subFolderName: String
    ): Result<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$subFolderName")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val resolver = context.contentResolver
            val uri: Uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                ?: return Result.failure(Exception("Could not create MediaStore Downloads entry"))

            resolver.openOutputStream(uri)?.use { outputStream ->
                FileInputStream(sourceFile).use { inputStream ->
                    inputStream.copyTo(outputStream)
                }
            }

            contentValues.clear()
            contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, contentValues, null, null)

            Result.success("Downloads/$subFolderName/$fileName")
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                subFolderName
            )
            downloadsDir.mkdirs()
            val targetFile = resolveUniqueFile(downloadsDir, fileName)
            sourceFile.copyTo(targetFile, overwrite = true)
            Result.success(targetFile.absolutePath)
        }
    }

    private fun resolveUniqueFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val base = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "").let { if (it.isNotEmpty()) ".$it" else "" }
        var idx = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$idx$ext")
            idx++
        }
        return candidate
    }

    private fun getAvailableBytes(dir: File): Long? {
        return try {
            if (!dir.exists()) dir.mkdirs()
            val stat = StatFs(dir.absolutePath)
            stat.availableBytes
        } catch (_: Exception) {
            null
        }
    }

    fun formatFreeSpace(bytes: Long?): String {
        if (bytes == null || bytes <= 0L) return ""
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        val mb = bytes / (1024.0 * 1024.0)
        return if (gb >= 1.0) {
            String.format(Locale.US, "%.1f GB free", gb)
        } else {
            String.format(Locale.US, "%.0f MB free", mb)
        }
    }

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext == "zip") return "application/zip"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}
