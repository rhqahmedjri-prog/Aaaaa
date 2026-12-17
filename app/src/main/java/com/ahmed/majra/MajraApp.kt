package com.ahmed.majra

import android.app.Application
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MajraApp : Application() {
    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            try {
                YoutubeDL.getInstance().init(this@MajraApp)
                FFmpeg.getInstance().init(this@MajraApp)
                engineReady.complete(true)
            } catch (e: Exception) {
                Log.e("MajraApp", "Engine init error", e)
                engineReady.complete(false)
            }
        }
    }

    companion object {
        private val appScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val engineReady = CompletableDeferred<Boolean>()
    }
}
