package com.watermark.camera.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import com.watermark.camera.R
import com.watermark.camera.databinding.ActivityMainBinding
import com.watermark.camera.ui.permission.PermissionIntroState
import com.watermark.camera.util.Logger
import com.watermark.camera.util.Motion
import com.watermark.camera.util.UiPrefs
import com.watermark.camera.util.dimenPx
import dagger.hilt.android.AndroidEntryPoint

/**
 * 应用外壳（规范 §2 / §10）：
 * - 导航宿主承载全部页面；
 * - 首启显示一屏授权说明，之后相机 → 定位串行请求，间隔 ≥300ms；
 * - 不做每次回前台重复请求。
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "MainActivity"
    }

    private lateinit var binding: ActivityMainBinding

    private val introCameraLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        Logger.i(TAG, "intro camera granted=$granted")
        binding.root.postDelayed({
            introLocationLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }, resources.getInteger(R.integer.permission_request_gap).toLong())
    }

    private val introLocationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        Logger.i(TAG, "intro location granted=$granted")
        finishIntro()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        UiPrefs.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyInsets()
        applySystemBarIcons()

        binding.btnIntroContinue.setOnClickListener { startIntroFlow() }
        binding.btnIntroLater.setOnClickListener { finishIntro() }
        val show = !PermissionIntroState.isDone(this)
        binding.permissionIntro.visibility = if (show) View.VISIBLE else View.GONE
        if (show) animateIntro()
    }

    override fun onResume() {
        super.onResume()
        applySystemBarIcons()
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.appRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.introContent.updatePadding(
                left = bars.left + dimenPx(R.dimen.page_margin),
                right = bars.right + dimenPx(R.dimen.page_margin),
                top = bars.top + dimenPx(R.dimen.space_8),
                bottom = bars.bottom + dimenPx(R.dimen.space_6)
            )
            insets
        }
        ViewCompat.requestApplyInsets(binding.appRoot)
    }

    private fun applySystemBarIcons() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        val light = !UiPrefs.isNight(this)
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = light
    }

    private fun animateIntro() {
        if (!Motion.enabled(this)) return
        val views = listOf(
            binding.tvIntroTitle, binding.introCameraCard,
            binding.introLocationCard, binding.tvIntroNote
        )
        val offset = dimenPx(R.dimen.space_2).toFloat()
        views.forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = offset
            view.animate().alpha(1f).translationY(0f)
                .setStartDelay(index * resources.getInteger(R.integer.stagger_delay).toLong())
                .setDuration(Motion.length(this, R.integer.motion_medium))
                .start()
        }
    }

    private fun startIntroFlow() {
        binding.btnIntroContinue.isEnabled = false
        introCameraLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun finishIntro() {
        PermissionIntroState.markDone(this)
        binding.permissionIntro.visibility = View.GONE
        binding.btnIntroContinue.isEnabled = true
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}