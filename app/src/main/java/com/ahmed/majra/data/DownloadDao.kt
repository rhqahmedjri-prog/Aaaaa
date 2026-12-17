package com.ahmed.majra.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY sortOrder ASC, createdAt DESC")
    fun observeAll(): Flow<List<DownloadItem>>

    @Query("SELECT * FROM downloads WHERE status = 'pending' ORDER BY sortOrder ASC, createdAt ASC LIMIT 1")
    suspend fun getNextPending(): DownloadItem?

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DownloadItem?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: DownloadItem): Long

    @Query("UPDATE downloads SET status = :status, errorMessage = :err WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, err: String = "")

    @Query("UPDATE downloads SET status = 'downloading', progress = :progress, speedText = :speed, etaText = :eta, downloadedBytes = :downloaded WHERE id = :id")
    suspend fun updateProgress(id: Long, progress: Int, speed: String, eta: String, downloaded: Long)

    @Query("UPDATE downloads SET status = 'completed', progress = 100, filePath = :path, totalSizeBytes = :size, downloadedBytes = :size, speedText = '', etaText = '' WHERE id = :id")
    suspend fun markCompleted(id: Long, path: String, size: Long)

    @Query("UPDATE downloads SET status = 'pending', progress = 0, downloadedBytes = 0, speedText = '', etaText = '', errorMessage = '' WHERE id = :id")
    suspend fun resetToPending(id: Long)

    @Query("UPDATE downloads SET sortOrder = :order WHERE id = :id")
    suspend fun updateSortOrder(id: Long, order: Int)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads WHERE status = 'completed'")
    suspend fun deleteCompleted()
}
