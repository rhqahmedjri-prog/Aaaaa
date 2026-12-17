package com.ahmed.majra.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.ahmed.majra.MajraApp
import com.ahmed.majra.R
import com.ahmed.majra.data.AppDatabase
import com.ahmed.majra.data.AppPrefs
import com.ahmed.majra.data.DownloadItem
import com.ahmed.majra.util.FormatUtils
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class DownloadQueueWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    private val dao = AppDatabase.getInstance(appContext).downloadDao()
    private val prefs = AppPrefs(appContext)
    private val notifManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override suspend fun doWork(): Result {
        MajraApp.engineReady.await()
        ensureChannel()
        setForeground(createForegroundInfo(applicationContext.getString(R.string.notif_downloading), 0, true))

        val pctRegex = Regex("\\[download\\]\\s+([0-9]+(?:\\.[0-9]+)?)%")
        val speedRegex = Regex("at\\s+([0-9.]+[A-Za-z]+/s)")
        val etaRegex = Regex("ETA\\s+([0-9:]+)")

        while (!isStopped) {
            val nextItem = dao.getNextPending() ?: break
            dao.updateStatus(nextItem.id, DownloadItem.STATUS_DOWNLOADING)

            try {
                val baseDir = FormatUtils.getDefaultMajraDir()
                val targetDir = if (prefs.autoSort) {
                    val sub = if (nextItem.mediaType == "audio") "Audio" else "Video"
                    File(baseDir, sub).apply { mkdirs() }
                } else baseDir

                val cleanName = FormatUtils.sanitizeFileName(nextItem.title)
                val uniqueName = FormatUtils.uniqueBaseName(targetDir, cleanName)
                val outTemplate = File(targetDir, "$uniqueName.%(ext)s").absolutePath

                val request = YoutubeDLRequest(nextItem.url).apply {
                    addOption("--no-playlist")
                    addOption("--continue")
                    addOption("--retries", "infinite")
                    addOption("--fragment-retries", "infinite")
                    addOption("--concurrent-fragments", "4")
                    addOption("--no-mtime")
                    addOption("--newline")
                    addOption("-o", outTemplate)

                    if (prefs.speedLimit != "unlimited") {
                        addOption("--limit-rate", prefs.speedLimit)
                    }

                    if (nextItem.mediaType == "audio") {
                        addOption("-x")
                        addOption("--audio-format", "mp3")
                        if (prefs.embedCover) addOption("--embed-thumbnail")
                    } else {
                        if (nextItem.formatId.isNotBlank()) {
                            addOption("-f", nextItem.formatId)
                        } else {
                            addOption("-f", "best[ext=mp4]/bestvideo[ext=mp4]+bestaudio[ext=m4a]/best")
                        }
                        addOption("--merge-output-format", "mp4")
                        if (nextItem.includeSubtitles) {
                            addOption("--write-subs")
                            addOption("--write-auto-subs")
                            addOption("--sub-langs", "ar,en.*")
                            addOption("--embed-subs")
                        }
                    }

                    // Support partial trim (start only -> to end, end only -> from 00:00)
                    val sTrim = nextItem.trimStart.trim()
                    val eTrim = nextItem.trimEnd.trim()
                    if (sTrim.isNotEmpty() || eTrim.isNotEmpty()) {
                        val startVal = sTrim.ifEmpty { "00:00" }
                        val endVal = eTrim.ifEmpty { "inf" }
                        addOption("--download-sections", "*$startVal-$endVal")
                    }
                }

                val progressScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
                var lastPct = -1
                var lastUpdateMs = 0L

                val response = YoutubeDL.getInstance().execute(request, nextItem.id.toString()) { progress, etaInSeconds, line ->
                    val parsedPct = pctRegex.find(line)?.groupValues?.get(1)?.toFloatOrNull()?.toInt()
                    val rawPct = if (progress > 0f) progress.toInt() else (parsedPct ?: lastPct.coerceAtLeast(0))
                    val pct = rawPct.coerceIn(0, 100)
                    val speed = speedRegex.find(line)?.groupValues?.get(1) ?: ""
                    val eta = etaRegex.find(line)?.groupValues?.get(1)
                        ?: if (etaInSeconds > 0) "${etaInSeconds}s" else ""

                    val now = System.currentTimeMillis()
                    if (pct != lastPct || now - lastUpdateMs > 600L) {
                        lastPct = pct
                        lastUpdateMs = now
                        val notifText = if (speed.isNotBlank()) "$pct% • $speed" else "$pct%"
                        setForegroundAsync(createForegroundInfo(nextItem.title, pct, pct == 0, notifText))
                        progressScope.launch {
                            dao.updateProgress(nextItem.id, pct, speed, eta, 0L)
                        }
                    }
                }

                val matchedFile = targetDir.listFiles()
                    ?.filter { it.isFile && it.nameWithoutExtension == uniqueName }
                    ?.maxByOrNull { it.lastModified() }

                val finalPath = matchedFile?.absolutePath ?: ""
                val finalSize = matchedFile?.length() ?: nextItem.totalSizeBytes

                if (finalPath.isNotBlank() && prefs.scanGallery) {
                    MediaScannerConnection.scanFile(applicationContext, arrayOf(finalPath), null, null)
                }

                dao.markCompleted(nextItem.id, finalPath, finalSize)
                response.exitCode
            } catch (e: Exception) {
                if (isStopped) {
                    dao.updateStatus(nextItem.id, DownloadItem.STATUS_PAUSED)
                } else {
                    dao.updateStatus(nextItem.id, DownloadItem.STATUS_FAILED, e.message ?: "Error")
                }
            }
        }

        return Result.success()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                applicationContext.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            notifManager.createNotificationChannel(ch)
        }
    }

    private fun createForegroundInfo(
        title: String,
        progress: Int,
        indeterminate: Boolean,
        subText: String? = null
    ): ForegroundInfo {
        val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setProgress(100, progress, indeterminate)
            .setOngoing(true)
        if (!subText.isNullOrBlank()) builder.setContentText(subText)
        val notification = builder.build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIF_ID, notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "majra_downloads"
        const val NOTIF_ID = 701
        const val UNIQUE_WORK_NAME = "majra_download_queue"

        fun enqueue(context: Context, wifiOnly: Boolean) {
            val network = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            val req = OneTimeWorkRequestBuilder<DownloadQueueWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, req)
        }
    }
}
