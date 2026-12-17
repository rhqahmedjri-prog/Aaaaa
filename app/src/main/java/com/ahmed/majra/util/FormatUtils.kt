package com.ahmed.majra.util

import android.os.Environment
import android.os.StatFs
import java.io.File
import java.util.Locale

object FormatUtils {
    fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(100).ifEmpty { "majra_media" }
    }

    fun uniqueBaseName(dir: File, baseName: String): String {
        val existing = dir.listFiles()?.map { it.nameWithoutExtension }?.toSet().orEmpty()
        if (baseName !in existing) return baseName
        var idx = 1
        while ("$baseName ($idx)" in existing) {
            idx++
        }
        return "$baseName ($idx)"
    }

    fun isValidUrl(url: String): Boolean {
        return url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
    }

    fun isValidTime(text: String): Boolean {
        if (text.isBlank()) return true
        return Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$").matches(text.trim()) || Regex("^\\d+$").matches(text.trim())
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(Locale.US, "%.2f GB", mb / 1024.0)
        } else {
            String.format(Locale.US, "%.1f MB", mb)
        }
    }

    fun qualityDescription(height: Int, isArabic: Boolean): String {
        return when {
            height >= 2160 -> if (isArabic) "4K فائقة" else "4K Ultra"
            height >= 1080 -> if (isArabic) "عالية جداً" else "Full HD"
            height >= 720 -> if (isArabic) "عالية" else "HD"
            height >= 480 -> if (isArabic) "متوسطة" else "Medium"
            height >= 360 -> if (isArabic) "منخفضة" else "Low"
            else -> if (isArabic) "توفير بيانات" else "Data Saver"
        }
    }

    fun getDefaultMajraDir(): File {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Majra")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun calculateFolderSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f -> if (f.isFile) total += f.length() }
        return total
    }

    fun getAvailableBytes(): Long {
        return try {
            val stat = StatFs(Environment.getExternalStorageDirectory().path)
            stat.availableBlocksLong * stat.blockSizeLong
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
    }
}
