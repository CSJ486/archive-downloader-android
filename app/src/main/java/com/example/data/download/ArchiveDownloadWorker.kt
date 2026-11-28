package com.example.data.download

import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.util.DownloadStorageManager
import com.example.util.StorageLocationType
import com.example.util.ZipUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class ArchiveDownloadWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        const val KEY_IDENTIFIER = "KEY_IDENTIFIER"
        const val KEY_FILE_NAMES = "KEY_FILE_NAMES"
        const val KEY_DOWNLOAD_URLS = "KEY_DOWNLOAD_URLS"
        const val KEY_BUNDLE_ZIP = "KEY_BUNDLE_ZIP"
        const val KEY_STORAGE_TYPE = "KEY_STORAGE_TYPE"
        const val KEY_STORAGE_PATH_OR_URI = "KEY_STORAGE_PATH_OR_URI"
        const val KEY_STORAGE_LABEL = "KEY_STORAGE_LABEL"

        // Output and progress keys
        const val PROGRESS_PERCENT = "PROGRESS_PERCENT"
        const val CURRENT_FILE = "CURRENT_FILE"
        const val CURRENT_FILE_INDEX = "CURRENT_FILE_INDEX"
        const val CURRENT_FILE_PERCENT = "CURRENT_FILE_PERCENT"
        const val COMPLETED_FILES_COUNT = "COMPLETED_FILES_COUNT"
        const val TOTAL_FILES_COUNT = "TOTAL_FILES_COUNT"
        const val RESULT_OUTPUT_PATH = "RESULT_OUTPUT_PATH"
        const val RESULT_IS_ZIP = "RESULT_IS_ZIP"
        const val ERROR_MESSAGE = "ERROR_MESSAGE"
    }

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    @Volatile
    private var activeCall: Call? = null

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        DownloadNotificationHelper.createNotificationChannel(context)

        val identifier = inputData.getString(KEY_IDENTIFIER) ?: "archive_item"
        val fileNames = inputData.getStringArray(KEY_FILE_NAMES)?.filterNotNull()?.toTypedArray() ?: emptyArray()
        val downloadUrls = inputData.getStringArray(KEY_DOWNLOAD_URLS)?.filterNotNull()?.toTypedArray() ?: emptyArray()
        val bundleAsZip = inputData.getBoolean(KEY_BUNDLE_ZIP, true)

        val storageTypeName = inputData.getString(KEY_STORAGE_TYPE) ?: StorageLocationType.PUBLIC_DOWNLOADS.name
        val storageType = runCatching { StorageLocationType.valueOf(storageTypeName) }
            .getOrDefault(StorageLocationType.PUBLIC_DOWNLOADS)
        val storagePathOrUri = inputData.getString(KEY_STORAGE_PATH_OR_URI) ?: ""

        if (fileNames.isEmpty() || downloadUrls.isEmpty() || fileNames.size != downloadUrls.size) {
            val err = "Invalid download arguments: files list is empty."
            DownloadNotificationHelper.showErrorNotification(context, id, "Download Failed", err)
            return@withContext Result.failure(workDataOf(ERROR_MESSAGE to err))
        }

        val totalFiles = fileNames.size
        val downloadedFiles = mutableListOf<File>()
        val downloadDir = File(context.cacheDir, "downloads_${identifier}_${id}").apply { mkdirs() }

        // Start initial foreground service notification (foregroundServiceType = dataSync)
        updateForegroundNotification(
            title = "Downloading $identifier",
            content = "Preparing $totalFiles file(s)...",
            progress = 0
        )

        try {
            for (i in fileNames.indices) {
                currentCoroutineContext().ensureActive()
                if (isStopped) {
                    activeCall?.cancel()
                    cleanup(downloadDir)
                    return@withContext Result.failure(workDataOf(ERROR_MESSAGE to "Download cancelled."))
                }

                val fileName = fileNames[i]
                val downloadUrl = downloadUrls[i]
                val targetFile = File(downloadDir, fileName).apply { parentFile?.mkdirs() }

                val basePercent = (i * 100) / totalFiles
                updateProgress(
                    currentFile = fileName,
                    currentFileIndex = i,
                    currentFilePercent = 0,
                    completedFiles = i,
                    totalFiles = totalFiles,
                    percent = basePercent
                )
                updateForegroundNotification(
                    title = "Downloading: $fileName",
                    content = "File ${i + 1} of $totalFiles • $basePercent%",
                    progress = basePercent
                )

                val downloadSuccess = downloadSingleFile(downloadUrl, targetFile) { fileBytesDownloaded, fileTotalBytes ->
                    if (isStopped) {
                        activeCall?.cancel()
                        return@downloadSingleFile
                    }
                    val fileFraction = if (fileTotalBytes > 0) fileBytesDownloaded.toFloat() / fileTotalBytes else 0f
                    val filePercent = if (fileTotalBytes > 0) (fileFraction * 100f).toInt().coerceIn(0, 99) else 0
                    val overallPercent = (basePercent + (fileFraction * (100f / totalFiles))).toInt().coerceIn(0, 99)

                    updateProgress(
                        currentFile = fileName,
                        currentFileIndex = i,
                        currentFilePercent = filePercent,
                        completedFiles = i,
                        totalFiles = totalFiles,
                        percent = overallPercent
                    )

                    updateForegroundNotification(
                        title = "Downloading: $fileName",
                        content = "File ${i + 1} of $totalFiles • $overallPercent%",
                        progress = overallPercent
                    )
                }

                if (isStopped) {
                    cleanup(downloadDir)
                    return@withContext Result.failure(workDataOf(ERROR_MESSAGE to "Download cancelled."))
                }

                if (!downloadSuccess) {
                    cleanup(downloadDir)
                    val err = "Failed to download $fileName from Archive.org"
                    DownloadNotificationHelper.showErrorNotification(context, id, "Download Failed", err)
                    return@withContext Result.failure(
                        workDataOf(ERROR_MESSAGE to "Failed to download $fileName from $downloadUrl")
                    )
                }

                updateProgress(
                    currentFile = fileName,
                    currentFileIndex = i,
                    currentFilePercent = 100,
                    completedFiles = i + 1,
                    totalFiles = totalFiles,
                    percent = ((i + 1) * 100) / totalFiles
                )

                downloadedFiles.add(targetFile)
            }

            var finalOutputPath = ""
            var isZipResult = false

            if (bundleAsZip) {
                updateProgress(
                    currentFile = "Compressing to ZIP archive...",
                    currentFileIndex = totalFiles,
                    currentFilePercent = 100,
                    completedFiles = totalFiles,
                    totalFiles = totalFiles,
                    percent = 95
                )

                val zipFile = File(context.cacheDir, "${identifier}_${System.currentTimeMillis()}.zip")
                val zipResult = ZipUtil.createZipArchive(downloadedFiles, zipFile) { entryName, percent ->
                    setForegroundAsync(
                        createForegroundInfo(
                            title = "Bundling ZIP archive...",
                            content = "Adding $entryName ($percent%)",
                            progress = percent
                        )
                    )
                }

                if (zipResult.isSuccess) {
                    val exportResult = DownloadStorageManager.exportFileToLocation(
                        context = context,
                        sourceFile = zipFile,
                        desiredFileName = "$identifier.zip",
                        locationType = storageType,
                        locationPathOrUri = storagePathOrUri,
                        subFolderName = "ArchiveDownloader"
                    )
                    finalOutputPath = exportResult.getOrElse {
                        zipFile.delete()
                        cleanup(downloadDir)
                        val err = it.localizedMessage ?: "Failed to save ZIP to destination."
                        DownloadNotificationHelper.showErrorNotification(context, id, "Download Failed", err)
                        return@withContext Result.failure(workDataOf(ERROR_MESSAGE to err))
                    }
                    isZipResult = true
                    zipFile.delete()
                    ZipUtil.clearExternalCacheTempFiles(context)
                } else {
                    cleanup(downloadDir)
                    val err = zipResult.exceptionOrNull()?.message ?: "ZIP compression failed."
                    DownloadNotificationHelper.showErrorNotification(context, id, "ZIP Compression Failed", err)
                    return@withContext Result.failure(workDataOf(ERROR_MESSAGE to err))
                }
            } else {
                // Export each downloaded file to the user's selected storage location
                val exportedPaths = mutableListOf<String>()
                for ((idx, file) in downloadedFiles.withIndex()) {
                    val exportResult = DownloadStorageManager.exportFileToLocation(
                        context = context,
                        sourceFile = file,
                        desiredFileName = fileNames[idx],
                        locationType = storageType,
                        locationPathOrUri = storagePathOrUri,
                        subFolderName = "ArchiveDownloader/$identifier"
                    )
                    exportedPaths.add(
                        exportResult.getOrElse {
                            cleanup(downloadDir)
                            val err = it.localizedMessage ?: "Failed to save ${file.name} to storage."
                            DownloadNotificationHelper.showErrorNotification(context, id, "Export Failed", err)
                            return@withContext Result.failure(workDataOf(ERROR_MESSAGE to err))
                        }
                    )
                }
                finalOutputPath = exportedPaths.lastOrNull() ?: ""
                ZipUtil.clearExternalCacheTempFiles(context)
            }

            DownloadNotificationHelper.showCompletedNotification(
                context = context,
                workId = id,
                title = "Download Complete",
                message = if (bundleAsZip) {
                    "ZIP archive saved to $finalOutputPath"
                } else {
                    "Saved $totalFiles file(s) to $finalOutputPath"
                }
            )

            setProgress(
                workDataOf(
                    PROGRESS_PERCENT to 100,
                    CURRENT_FILE to "Finished",
                    CURRENT_FILE_INDEX to totalFiles,
                    CURRENT_FILE_PERCENT to 100,
                    COMPLETED_FILES_COUNT to totalFiles,
                    TOTAL_FILES_COUNT to totalFiles,
                    RESULT_OUTPUT_PATH to finalOutputPath,
                    RESULT_IS_ZIP to isZipResult
                )
            )

            cleanup(downloadDir)

            Result.success(
                workDataOf(
                    RESULT_OUTPUT_PATH to finalOutputPath,
                    RESULT_IS_ZIP to isZipResult,
                    TOTAL_FILES_COUNT to totalFiles
                )
            )
        } catch (ce: CancellationException) {
            activeCall?.cancel()
            cleanup(downloadDir)
            throw ce
        } catch (e: Exception) {
            cleanup(downloadDir)
            val err = e.localizedMessage ?: "Unknown network error"
            DownloadNotificationHelper.showErrorNotification(
                context = context,
                workId = id,
                title = "Download Failed",
                errorMessage = err
            )

            Result.failure(workDataOf(ERROR_MESSAGE to err))
        }
    }

    private suspend fun downloadSingleFile(
        url: String,
        targetFile: File,
        onFileProgress: suspend (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ): Boolean {
        return try {
            val request = Request.Builder().url(url).build()
            val call = httpClient.newCall(request)
            activeCall = call
            call.execute().use { response ->
                if (!response.isSuccessful) return false
                val body = response.body ?: return false
                val contentLength = body.contentLength()

                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { fos ->
                        BufferedOutputStream(fos).use { output ->
                            val buffer = ByteArray(8192)
                            var bytesRead: Int
                            var totalBytesDownloaded = 0L
                            var lastReportTime = 0L

                            while (input.read(buffer).also { bytesRead = it } != -1) {
                                if (isStopped) {
                                    call.cancel()
                                    return false
                                }
                                output.write(buffer, 0, bytesRead)
                                totalBytesDownloaded += bytesRead

                                val now = System.currentTimeMillis()
                                if (now - lastReportTime > 250) {
                                    lastReportTime = now
                                    onFileProgress(totalBytesDownloaded, contentLength)
                                }
                            }
                            output.flush()
                        }
                    }
                }
            }
            activeCall = null
            true
        } catch (e: Exception) {
            activeCall = null
            targetFile.delete()
            false
        }
    }

    private suspend fun updateProgress(
        currentFile: String,
        currentFileIndex: Int,
        currentFilePercent: Int,
        completedFiles: Int,
        totalFiles: Int,
        percent: Int
    ) {
        setProgress(
            workDataOf(
                PROGRESS_PERCENT to percent,
                CURRENT_FILE to currentFile,
                CURRENT_FILE_INDEX to currentFileIndex,
                CURRENT_FILE_PERCENT to currentFilePercent,
                COMPLETED_FILES_COUNT to completedFiles,
                TOTAL_FILES_COUNT to totalFiles
            )
        )
    }

    private suspend fun updateForegroundNotification(
        title: String,
        content: String,
        progress: Int
    ) {
        val foregroundInfo = createForegroundInfo(title = title, content = content, progress = progress)
        try {
            setForeground(foregroundInfo)
        } catch (_: Exception) {
            // Fallback to posting notification directly if foreground promotion is restricted
            notificationManager.notify(DownloadNotificationHelper.NOTIFICATION_ID, foregroundInfo.notification)
        }
    }

    private fun createForegroundInfo(
        title: String = "Internet Archive Downloader",
        content: String,
        progress: Int
    ): ForegroundInfo {
        val notification = DownloadNotificationHelper.buildProgressNotification(
            context = context,
            title = title,
            content = content,
            progress = progress,
            cancelIntent = WorkManager.getInstance(context).createCancelPendingIntent(id)
        ).build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                DownloadNotificationHelper.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(DownloadNotificationHelper.NOTIFICATION_ID, notification)
        }
    }

    private fun cleanup(dir: File) {
        try {
            dir.deleteRecursively()
        } catch (_: Exception) {}
    }
}
