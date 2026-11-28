package com.example.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ZipUtil {

    private const val BUFFER_SIZE = 8192

    /**
     * Programmatically bundles a list of files into a localized ZIP archive.
     *
     * @param inputFiles List of locally downloaded files to include.
     * @param outputZipFile The target destination .zip file.
     * @param onProgress Callback invoked per entry with (filename, currentProgress 0..100).
     */
    suspend fun createZipArchive(
        inputFiles: List<File>,
        outputZipFile: File,
        onProgress: ((entryName: String, progressPercent: Int) -> Unit)? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            outputZipFile.parentFile?.mkdirs()
            val totalBytes = inputFiles.sumOf { it.length() }.coerceAtLeast(1L)
            var bytesWritten = 0L

            FileOutputStream(outputZipFile).use { fos ->
                BufferedOutputStream(fos).use { bos ->
                    ZipOutputStream(bos).use { zos ->
                        zos.setLevel(5) // Balanced compression level
                        val addedNames = mutableSetOf<String>()

                        inputFiles.forEachIndexed { index, file ->
                            if (!file.exists() || !file.isFile) return@forEachIndexed

                            var entryName = file.name
                            // Ensure unique entry names in zip
                            var counter = 1
                            while (addedNames.contains(entryName)) {
                                val nameWithoutExt = file.nameWithoutExtension
                                val ext = file.extension.let { if (it.isNotEmpty()) ".$it" else "" }
                                entryName = "${nameWithoutExt}_$counter$ext"
                                counter++
                            }
                            addedNames.add(entryName)

                            val zipEntry = ZipEntry(entryName).apply {
                                time = file.lastModified()
                                size = file.length()
                            }
                            zos.putNextEntry(zipEntry)

                            FileInputStream(file).use { fis ->
                                BufferedInputStream(fis, BUFFER_SIZE).use { bis ->
                                    val buffer = ByteArray(BUFFER_SIZE)
                                    var count: Int
                                    while (bis.read(buffer).also { count = it } != -1) {
                                        zos.write(buffer, 0, count)
                                        bytesWritten += count
                                        val percent = ((bytesWritten.toDouble() / totalBytes) * 100).toInt().coerceIn(0, 100)
                                        onProgress?.invoke(entryName, percent)
                                    }
                                }
                            }
                            zos.closeEntry()
                        }
                    }
                }
            }
            Result.success(outputZipFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Saves or copies a zip archive into the public Downloads directory.
     * Compatible with Android 10+ (API 29+) MediaStore scoped storage and legacy storage.
     */
    suspend fun exportZipToPublicDownloads(
        context: Context,
        sourceZipFile: File,
        desiredZipName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val fileName = if (desiredZipName.endsWith(".zip")) desiredZipName else "$desiredZipName.zip"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ArchiveDownloader")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val resolver = context.contentResolver
                val uri: Uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                    ?: return@withContext Result.failure(Exception("Could not create MediaStore entry"))

                resolver.openOutputStream(uri)?.use { outputStream ->
                    FileInputStream(sourceZipFile).use { inputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }

                contentValues.clear()
                contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)

                Result.success("Downloads/ArchiveDownloader/$fileName")
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "ArchiveDownloader"
                )
                downloadsDir.mkdirs()
                val targetFile = File(downloadsDir, fileName)
                sourceZipFile.copyTo(targetFile, overwrite = true)
                Result.success(targetFile.absolutePath)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Automatically clears cached temporary files and folders in the app's external/internal cache
     * directory once the ZIP creation process completes successfully.
     */
    fun clearExternalCacheTempFiles(context: Context) {
        try {
            // Clear external cache directory
            context.externalCacheDir?.listFiles()?.forEach { file ->
                try {
                    if (file.isDirectory) {
                        file.deleteRecursively()
                    } else {
                        file.delete()
                    }
                } catch (_: Exception) {}
            }
            // Clear internal cache directory temporary downloads and zips
            context.cacheDir?.listFiles()?.forEach { file ->
                try {
                    if (file.name.startsWith("downloads_") || file.name.startsWith("temp_") || file.name.endsWith(".zip") || file.name.endsWith(".tmp")) {
                        if (file.isDirectory) {
                            file.deleteRecursively()
                        } else {
                            file.delete()
                        }
                    }
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
    }
}
