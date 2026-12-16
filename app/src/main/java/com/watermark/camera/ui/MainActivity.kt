package com.watermark.camera.ui

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.watermark.camera.data.time.TrustedTimeProvider
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.util.UiPrefs
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

/**
 * 应用外壳（docs/16 §2）。
 *
 * - 主题在 setContent 之前套用，避免首帧闪白；
 * - 边到边：状态栏/导航栏透明，图标明暗跟随夜间模式；
 * - 页面全部由 Compose 承载，Activity 只负责窗口级设置。
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var trustedTimeProvider: TrustedTimeProvider

    override fun onCreate(savedInstanceState: Bundle?) {
        UiPrefs.applyTheme(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { trustedTimeProvider.runAutomaticSync() }
        }
        setContent {
            WmTheme {
                val view = LocalView.current
                val dark = isSystemInDarkTheme()
                SideEffect {
                    val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
                    val controller = WindowInsetsControllerCompat(window, view)
                    controller.isAppearanceLightStatusBars = !dark
                    controller.isAppearanceLightNavigationBars = !dark
                }
                WatermarkApp()
            }
        }
    }
}
