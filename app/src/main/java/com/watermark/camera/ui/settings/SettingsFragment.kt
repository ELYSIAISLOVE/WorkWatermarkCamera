package com.watermark.camera.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.watermark.camera.BuildConfig
import com.watermark.camera.R
import com.watermark.camera.data.time.TrustedTimeProvider
import com.watermark.camera.databinding.FragmentSettingsBinding
import com.watermark.camera.ui.common.BaseFragment
import com.watermark.camera.ui.common.Feedback
import com.watermark.camera.util.Haptics
import com.watermark.camera.util.Motion
import com.watermark.camera.util.UiPrefs
import com.watermark.camera.util.formatTimeHm
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 设置（规范 §9）：唯一设置入口，只放全局偏好，改动即时生效。
 */
@AndroidEntryPoint
class SettingsFragment : BaseFragment<FragmentSettingsBinding>() {

    @Inject
    lateinit var trustedTimeProvider: TrustedTimeProvider

    override fun inflateBinding(
        inflater: LayoutInflater,
        container: ViewGroup?
    ): FragmentSettingsBinding = FragmentSettingsBinding.inflate(inflater, container, false)

    override fun initViews() {
        applyInsets()
        applySystemBarIcons()
        binding.btnSettingsBack.setOnClickListener { findNavController().popBackStack() }
        setupTheme()
        setupSwitches()
        setupTimeAndLocation()
        setupAbout()
        binding.tvVersion.text = getString(R.string.settings_version, BuildConfig.VERSION_NAME)
    }

    override fun observeData() {
        // 静态设置页，无持续订阅
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.settingsRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.settingsTopBar.updatePadding(top = bars.top, left = bars.left, right = bars.right)
            insets
        }
        ViewCompat.requestApplyInsets(binding.settingsRoot)
    }

    private fun applySystemBarIcons() {
        val window = requireActivity().window
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        val light = !UiPrefs.isNight(requireContext())
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = light
    }

    private fun setupTheme() {
        when (UiPrefs.themeMode(requireContext())) {
            UiPrefs.THEME_LIGHT -> binding.toggleTheme.check(R.id.btnThemeLight)
            UiPrefs.THEME_DARK -> binding.toggleTheme.check(R.id.btnThemeDark)
            else -> binding.toggleTheme.check(R.id.btnThemeSystem)
        }
        binding.toggleTheme.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.btnThemeLight -> UiPrefs.THEME_LIGHT
                R.id.btnThemeDark -> UiPrefs.THEME_DARK
                else -> UiPrefs.THEME_SYSTEM
            }
            UiPrefs.get(requireContext()).edit().putString(UiPrefs.THEME, mode).apply()
            AppCompatDelegate.setDefaultNightMode(
                when (mode) {
                    UiPrefs.THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                    UiPrefs.THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
                    else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                }
            )
        }
    }

    private fun setupSwitches() {
        val prefs = UiPrefs.get(requireContext())
        binding.swKeepScreenOn.isChecked = prefs.getBoolean(UiPrefs.KEEP_SCREEN_ON, true)
        binding.swGrid.isChecked = prefs.getBoolean(UiPrefs.GRID_LINES, false)
        binding.swHaptics.isChecked = prefs.getBoolean(UiPrefs.HAPTICS, true)
        binding.swShutterSound.isChecked = prefs.getBoolean(UiPrefs.SHUTTER_SOUND, true)

        binding.swKeepScreenOn.setOnCheckedChangeListener { view, checked ->
            prefs.edit().putBoolean(UiPrefs.KEEP_SCREEN_ON, checked).apply()
            Haptics.toggle(view, checked)
        }
        binding.swGrid.setOnCheckedChangeListener { view, checked ->
            prefs.edit().putBoolean(UiPrefs.GRID_LINES, checked).apply()
            Haptics.toggle(view, checked)
        }
        binding.swHaptics.setOnCheckedChangeListener { view, checked ->
            prefs.edit().putBoolean(UiPrefs.HAPTICS, checked).apply()
            Haptics.toggle(view, checked)
        }
        binding.swShutterSound.setOnCheckedChangeListener { view, checked ->
            prefs.edit().putBoolean(UiPrefs.SHUTTER_SOUND, checked).apply()
            Haptics.toggle(view, checked)
        }
    }

    private fun setupTimeAndLocation() {
        val window = requireActivity().window
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        refreshTimeState()
        binding.btnCalibrateNow.isVisible = true
        binding.btnCalibrateNow.setOnClickListener {
            it.isEnabled = false
            lifecycleScope.launch {
                runCatching { trustedTimeProvider.syncNow(force = true) }
                it.isEnabled = true
                refreshTimeState()
                Feedback.light(binding.root, getString(R.string.feedback_settings_saved))
            }
        }
        binding.btnLocationSettings.setOnClickListener {
            Feedback.openAppSettings(requireContext())
        }
    }

    private fun refreshTimeState() {
        val time = trustedTimeProvider.now()
        binding.tvTimeSource.text =
            getString(R.string.settings_time_source, time.source.label)
        binding.tvTimeLastSync.text = if (time.lastSyncAtMs > 0L) {
            getString(R.string.settings_time_last_sync, formatTimeHm(time.lastSyncAtMs))
        } else {
            getString(R.string.settings_time_last_sync, getString(R.string.settings_never))
        }
        val seconds = (time.offsetMs / 1000).toInt()
        binding.tvTimeOffset.text =
            getString(R.string.settings_time_offset, getString(R.string.settings_seconds, seconds))
    }

    private fun refreshLocationState() {
        val fine = ContextCompat.checkSelfPermission(
            requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        binding.tvLocationState.text = getString(
            when {
                fine -> R.string.settings_location_precise
                coarse -> R.string.settings_location_approximate
                else -> R.string.settings_location_denied
            }
        )
        binding.btnLocationSettings.isVisible = !(fine || coarse)
    }

    private fun setupAbout() {
        binding.rowPrivacy.setOnClickListener { openInfo("privacy") }
        binding.rowLicense.setOnClickListener { openInfo("license") }
    }

    private fun openInfo(page: String) {
        val args = Bundle().apply { putString(InfoPageFragment.ARG_PAGE, page) }
        runCatching { findNavController().navigate(R.id.action_settings_to_info, args) }
    }

    override fun onResume() {
        super.onResume()
        refreshTimeState()
        refreshLocationState()
    }

    override fun onPause() {
        super.onPause()
        if (!UiPrefs.keepScreenOn(requireContext())) {
            requireActivity().window.clearFlags(
                android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
    }
}