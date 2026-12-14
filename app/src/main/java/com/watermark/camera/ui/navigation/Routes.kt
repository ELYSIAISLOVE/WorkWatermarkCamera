package com.watermark.camera.ui.navigation

import android.net.Uri

/**
 * 路由表（docs/16 §4）。
 *
 * 用字符串路由而非 safeargs：重写期要减少构建脚本改动面，
 * 且查看器只需要一个 Uri 参数，字符串足够。
 */
object Routes {
    const val CAMERA = "camera"
    const val GALLERY = "gallery"
    const val COLLAGE = "collage"
    const val SETTINGS = "settings"
    const val ABOUT = "about"
    const val ONBOARDING = "onboarding"

    const val ARG_URI = "uri"
    const val VIEWER = "viewer/{$ARG_URI}"

    fun viewer(uri: String): String = "viewer/${Uri.encode(uri)}"
}
