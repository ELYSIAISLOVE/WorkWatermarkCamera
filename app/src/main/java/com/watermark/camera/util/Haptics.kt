package com.watermark.camera.util

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * 触感反馈（规范 §3.8）。
 *
 * 统一入口，且尊重应用内「触感反馈」开关；系统关闭触感时 performHapticFeedback 自身不触发。
 */
object Haptics {

    private const val PREFS = "ui_prefs"
    private const val KEY_HAPTICS = "haptics"

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_HAPTICS, true)

    /** 快门：CONFIRM（低版本退到 VIRTUAL_KEY）。 */
    fun confirm(view: View) {
        if (!enabled(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(constant)
    }

    /** 水印吸附 / 模板切换：CLOCK_TICK。 */
    fun clockTick(view: View) {
        if (!enabled(view.context)) return
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** 删除确认 / 失败：REJECT（低版本退到 LONG_PRESS）。 */
    fun reject(view: View) {
        if (!enabled(view.context)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(constant)
    }

    /**
     * 拨动开关：TOGGLE_ON / TOGGLE_OFF。
     *
     * 这两个常量是 API 34 才加入的，所以守卫也必须停在 34；
     * 用 `>= R` 会让 30–33 也走到这里（lint InlinedApi），虽然框架会忽略未知常量，但语义不对。
     */
    fun toggle(view: View, on: Boolean) {
        if (!enabled(view.context)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            view.performHapticFeedback(
                if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
            )
        }
    }
}
