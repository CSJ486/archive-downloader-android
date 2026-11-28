package com.example.data.local

import com.example.ui.DownloadTaskItem
import com.example.ui.DownloadTaskStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class LocalArchiveRepository(
    private val searchHistoryDao: SearchHistoryDao,
    private val favoritesDao: FavoritesDao,
    private val downloadTaskDao: DownloadTaskDao
) {
    val recentSearches: Flow<List<SearchQueryEntity>> = searchHistoryDao.getRecentQueries()

    val favorites: Flow<List<FavoriteItemEntity>> = favoritesDao.getAllFavorites()

    val downloadTasks: Flow<List<DownloadTaskItem>> = downloadTaskDao.getAllDownloadTasks()
        .map { entities -> entities.map { it.toDomain() } }

    suspend fun recordSearchQuery(rawQuery: String) {
        val cleaned = rawQuery.trim()
        if (cleaned.isBlank()) return
        searchHistoryDao.deleteByQuery(cleaned)
        searchHistoryDao.insertQuery(SearchQueryEntity(query = cleaned))
    }

    suspend fun deleteSearchQuery(query: String) {
        searchHistoryDao.deleteByQuery(query)
    }

    suspend fun clearSearchHistory() {
        searchHistoryDao.clearAll()
    }

    fun isFavorite(identifier: String): Flow<Boolean> = favoritesDao.isFavorite(identifier)

    suspend fun addFavorite(favorite: FavoriteItemEntity) {
        favoritesDao.insertFavorite(favorite)
    }

    suspend fun removeFavorite(identifier: String) {
        favoritesDao.deleteFavoriteById(identifier)
    }

    suspend fun getAllDownloadTaskEntitiesOnce(): List<DownloadTaskEntity> {
        return downloadTaskDao.getAllDownloadTasksOnce()
    }

    suspend fun getTasksForWork(workId: String): List<DownloadTaskEntity> {
        return downloadTaskDao.getTasksForWork(workId)
    }

    suspend fun upsertDownloadTasks(tasks: List<DownloadTaskEntity>) {
        downloadTaskDao.upsertTasks(tasks)
    }

    suspend fun deleteDownloadTask(taskId: String) {
        downloadTaskDao.deleteTaskById(taskId)
    }

    suspend fun clearFinishedDownloadTasks() {
        downloadTaskDao.clearFinishedTasks()
    }

    suspend fun clearAllDownloadTasks() {
        downloadTaskDao.clearAllTasks()
    }
}

private fun DownloadTaskEntity.toDomain(): DownloadTaskItem {
    val parsedWorkId = runCatching { UUID.fromString(workId) }.getOrElse { UUID.randomUUID() }
    val parsedStatus = runCatching { DownloadTaskStatus.valueOf(status) }.getOrDefault(DownloadTaskStatus.COMPLETED)
    return DownloadTaskItem(
        id = id,
        workId = parsedWorkId,
        identifier = identifier,
        fileName = fileName,
        fileIndex = fileIndex,
        progressPercent = progressPercent,
        status = parsedStatus,
        isZipBundle = isZipBundle,
        outputPath = outputPath,
        storageLocationLabel = storageLocationLabel,
        errorMessage = errorMessage,
        createdAt = createdAt
    )
}
