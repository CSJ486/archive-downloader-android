package com.example.util

import android.content.Context
import java.io.File

/**
 * ZipUtils helper alias / delegate class consuming local file paths and writing them
 * into a ZIP archive saved in the public Downloads directory.
 */
object ZipUtils {

    /**
     * Consumes local file paths and writes them into a ZIP archive saved in the public Downloads directory.
     *
     * @param context Android context
     * @param localFilePaths List of absolute file paths to local files
     * @param zipFileName Desired zip filename (e.g. "archive_download.zip")
     * @param onProgress Optional progress callback (entryName, progressPercent 0..100)
     */
    suspend fun zipFilesToDownloads(
        context: Context,
        localFilePaths: List<String>,
        zipFileName: String,
        onProgress: ((entryName: String, progressPercent: Int) -> Unit)? = null
    ): Result<String> {
        val files = localFilePaths.map { File(it) }.filter { it.exists() && it.isFile }
        if (files.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid files found for the provided paths"))
        }

        val tempZip = File(context.cacheDir, "temp_${System.currentTimeMillis()}.zip")
        val zipResult = ZipUtil.createZipArchive(files, tempZip, onProgress)
        return if (zipResult.isSuccess) {
            val exportResult = ZipUtil.exportZipToPublicDownloads(context, tempZip, zipFileName)
            tempZip.delete()
            exportResult
        } else {
            tempZip.delete()
            Result.failure(zipResult.exceptionOrNull() ?: Exception("Failed to build ZIP archive"))
        }
    }

    /**
     * Creates a ZIP archive from a list of File objects to an output destination file.
     */
    suspend fun createZipArchive(
        inputFiles: List<File>,
        outputZipFile: File,
        onProgress: ((entryName: String, progressPercent: Int) -> Unit)? = null
    ): Result<File> {
        return ZipUtil.createZipArchive(inputFiles, outputZipFile, onProgress)
    }

    /**
     * Exports an existing zip archive to the public Downloads folder.
     */
    suspend fun exportZipToPublicDownloads(
        context: Context,
        sourceZipFile: File,
        desiredZipName: String
    ): Result<String> {
        return ZipUtil.exportZipToPublicDownloads(context, sourceZipFile, desiredZipName)
    }

    /**
     * Automatically clears cached temp files in the app's external/internal cache directory.
     */
    fun clearExternalCacheTempFiles(context: Context) {
        ZipUtil.clearExternalCacheTempFiles(context)
    }
}
