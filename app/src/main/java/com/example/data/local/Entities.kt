package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "search_history")
data class SearchQueryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val query: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "favorites")
data class FavoriteItemEntity(
    @PrimaryKey val identifier: String,
    val title: String,
    val description: String,
    val mediaType: String,
    val savedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "download_tasks")
data class DownloadTaskEntity(
    @PrimaryKey val id: String,
    val workId: String,
    val identifier: String,
    val fileName: String,
    val fileIndex: Int,
    val progressPercent: Int = 0,
    val status: String,
    val isZipBundle: Boolean = false,
    val outputPath: String? = null,
    val storageLocationLabel: String = "Public Downloads",
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
