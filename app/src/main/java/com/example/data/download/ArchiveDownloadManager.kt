package com.example.data.download

import android.content.Context
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.util.DownloadLocationOption
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Coordinates background downloads from Internet Archive using WorkManager
 * and foreground progress/status notifications via [ArchiveDownloadWorker].
 */
class ArchiveDownloadManager(context: Context) {

    private val appContext: Context = context.applicationContext

    fun getWorkManager(): WorkManager {
        return try {
            WorkManager.getInstance(appContext)
        } catch (_: IllegalStateException) {
            runCatching {
                WorkManager.initialize(
                    appContext,
                    Configuration.Builder().build()
                )
            }
            WorkManager.getInstance(appContext)
        }
    }

    fun enqueueDownload(
        identifier: String,
        fileNames: Array<String?>,
        downloadUrls: Array<String?>,
        bundleAsZip: Boolean,
        location: DownloadLocationOption,
        scheduleLater: Boolean = false,
        requireWifi: Boolean = false,
        requireCharging: Boolean = false
    ): UUID {
        DownloadNotificationHelper.createNotificationChannel(appContext)

        val inputData = Data.Builder()
            .putString(ArchiveDownloadWorker.KEY_IDENTIFIER, identifier)
            .putStringArray(ArchiveDownloadWorker.KEY_FILE_NAMES, fileNames)
            .putStringArray(ArchiveDownloadWorker.KEY_DOWNLOAD_URLS, downloadUrls)
            .putBoolean(ArchiveDownloadWorker.KEY_BUNDLE_ZIP, bundleAsZip)
            .putString(ArchiveDownloadWorker.KEY_STORAGE_TYPE, location.type.name)
            .putString(ArchiveDownloadWorker.KEY_STORAGE_PATH_OR_URI, location.pathOrUri)
            .putString(ArchiveDownloadWorker.KEY_STORAGE_LABEL, location.title)
            .build()

        val constraintsBuilder = Constraints.Builder()
        if (scheduleLater || requireWifi) {
            constraintsBuilder.setRequiredNetworkType(NetworkType.UNMETERED)
        } else {
            constraintsBuilder.setRequiredNetworkType(NetworkType.CONNECTED)
        }
        if (scheduleLater || requireCharging) {
            constraintsBuilder.setRequiresCharging(true)
        }

        val workRequest = OneTimeWorkRequestBuilder<ArchiveDownloadWorker>()
            .setInputData(inputData)
            .setConstraints(constraintsBuilder.build())
            .build()

        getWorkManager().enqueueUniqueWork(
            "archive_download_${identifier}_${workRequest.id}",
            ExistingWorkPolicy.KEEP,
            workRequest
        )

        return workRequest.id
    }

    fun observeWork(workId: UUID): Flow<WorkInfo?> {
        return getWorkManager().getWorkInfoByIdFlow(workId)
    }

    fun cancelDownload(workId: UUID) {
        getWorkManager().cancelWorkById(workId)
    }
}
