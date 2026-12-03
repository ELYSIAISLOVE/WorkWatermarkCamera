package com.watermark.camera.util

import android.content.Context
import android.media.AudioManager
import android.media.MediaActionSound

/**
 * 快门声（规范 §3.8【微增】）：MediaActionSound 遵循系统静音与勿扰；设置里可关。
 */
object ShutterSound {

    private const val PREFS = "ui_prefs"
    private const val KEY_SOUND = "shutter_sound"

    private var sound: MediaActionSound? = null

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SOUND, true)

    fun play(context: Context) {
        if (!enabled(context)) return
        runCatching {
            val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (manager?.ringerMode == AudioManager.RINGER_MODE_SILENT) return
            val s = sound ?: MediaActionSound().also { sound = it }
            s.play(MediaActionSound.SHUTTER_CLICK)
        }
    }
}
