package com.watermark.camera.ui

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import android.content.SharedPreferences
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
            val dark = rememberResolvedAppTheme()
            WmTheme(darkTheme = dark) { WatermarkApp() }
        }
    }
}

/** Preference is authoritative when the ROM emits a transient configuration on 180° rotation. */
@Composable
private fun rememberResolvedAppTheme(): Boolean {
    val context = LocalContext.current
    var preference by remember(context) { mutableStateOf(UiPrefs.themeMode(context)) }
    DisposableEffect(context) {
        val prefs = UiPrefs.get(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == UiPrefs.THEME || key == null) preference = UiPrefs.themeMode(context)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        preference = UiPrefs.themeMode(context)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return UiPrefs.resolveDark(preference, isSystemInDarkTheme())
}
