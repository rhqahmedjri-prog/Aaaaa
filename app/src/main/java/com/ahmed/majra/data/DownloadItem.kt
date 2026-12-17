package com.ahmed.majra.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "downloads")
data class DownloadItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val mediaType: String, // "video" or "audio"
    val formatId: String,
    val qualityLabel: String,
    val totalSizeBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val progress: Int = 0,
    val speedText: String = "",
    val etaText: String = "",
    val status: String = STATUS_PENDING,
    val filePath: String = "",
    val sortOrder: Int = 0,
    val includeSubtitles: Boolean = false,
    val trimStart: String = "",
    val trimEnd: String = "",
    val errorMessage: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val STATUS_PENDING = "pending"
        const val STATUS_DOWNLOADING = "downloading"
        const val STATUS_PAUSED = "paused"
        const val STATUS_COMPLETED = "completed"
        const val STATUS_FAILED = "failed"
    }
}
