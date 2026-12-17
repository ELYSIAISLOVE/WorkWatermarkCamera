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
    const val ARG_FILTER = "filter"
    const val ARG_PROJECT = "project"
    const val VIEWER = "viewer/{$ARG_URI}?$ARG_FILTER={$ARG_FILTER}&$ARG_PROJECT={$ARG_PROJECT}"

    const val MARKUP = "markup/{$ARG_URI}"

    fun markup(uri: String): String = "markup/${Uri.encode(uri)}"

    fun viewer(uri: String, filter: String? = null, projectId: String? = null): String {
        val args = listOfNotNull(
            filter?.let { "$ARG_FILTER=${Uri.encode(it)}" },
            projectId?.let { "$ARG_PROJECT=${Uri.encode(it)}" },
        )
        return "viewer/${Uri.encode(uri)}" + if (args.isEmpty()) "" else args.joinToString("&", prefix = "?")
    }
}
