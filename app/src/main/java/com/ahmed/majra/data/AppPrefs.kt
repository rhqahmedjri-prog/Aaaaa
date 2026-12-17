package com.ahmed.majra.data

import android.content.Context

class AppPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("majra_prefs", Context.MODE_PRIVATE)

    var themeMode: String
        get() = prefs.getString("theme_mode", "system") ?: "system"
        set(v) = prefs.edit().putString("theme_mode", v).apply()

    var language: String
        get() = prefs.getString("language", "system") ?: "system"
        set(v) = prefs.edit().putString("language", v).apply()

    var folderLabel: String
        get() = prefs.getString("folder_label", "Download/Majra") ?: "Download/Majra"
        set(v) = prefs.edit().putString("folder_label", v).apply()

    var folderTreeUri: String
        get() = prefs.getString("folder_tree_uri", "") ?: ""
        set(v) = prefs.edit().putString("folder_tree_uri", v).apply()

    var autoSort: Boolean
        get() = prefs.getBoolean("auto_sort", true)
        set(v) = prefs.edit().putBoolean("auto_sort", v).apply()

    var scanGallery: Boolean
        get() = prefs.getBoolean("scan_gallery", true)
        set(v) = prefs.edit().putBoolean("scan_gallery", v).apply()

    var embedCover: Boolean
        get() = prefs.getBoolean("embed_cover", true)
        set(v) = prefs.edit().putBoolean("embed_cover", v).apply()

    var rememberQuality: Boolean
        get() = prefs.getBoolean("remember_quality", true)
        set(v) = prefs.edit().putBoolean("remember_quality", v).apply()

    var wifiOnly: Boolean
        get() = prefs.getBoolean("wifi_only", false)
        set(v) = prefs.edit().putBoolean("wifi_only", v).apply()

    var speedLimit: String
        get() = prefs.getString("speed_limit", "unlimited") ?: "unlimited"
        set(v) = prefs.edit().putString("speed_limit", v).apply()

    var concurrency: Int
        get() = prefs.getInt("concurrency", 1)
        set(v) = prefs.edit().putInt("concurrency", v).apply()

    var termsAccepted: Boolean
        get() = prefs.getBoolean("terms_accepted", false)
        set(v) = prefs.edit().putBoolean("terms_accepted", v).apply()
}
