package com.watermark.camera.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.navigation.fragment.findNavController
import com.watermark.camera.R
import com.watermark.camera.databinding.FragmentInfoPageBinding
import com.watermark.camera.ui.common.BaseFragment
import com.watermark.camera.util.UiPrefs
import dagger.hilt.android.AndroidEntryPoint

/**
 * 二级说明页（关于 / 隐私说明 / 开源许可），文案沿用现有内容（规范 §9.2）。
 */
@AndroidEntryPoint
class InfoPageFragment : BaseFragment<FragmentInfoPageBinding>() {

    companion object {
        const val ARG_PAGE = "info_page"
    }

    override fun inflateBinding(
        inflater: LayoutInflater,
        container: ViewGroup?
    ): FragmentInfoPageBinding = FragmentInfoPageBinding.inflate(inflater, container, false)

    override fun initViews() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.infoTopBar.updatePadding(top = bars.top, left = bars.left, right = bars.right)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
        val page = arguments?.getString(ARG_PAGE) ?: "about"
        val (title, body) = when (page) {
            "privacy" -> R.string.info_privacy_title to R.string.info_privacy_body
            "license" -> R.string.info_license_title to R.string.info_license_body
            else -> R.string.info_about_title to R.string.info_about_body
        }
        binding.tvInfoTitle.setText(title)
        binding.tvInfoBody.setText(body)
        binding.btnInfoBack.setOnClickListener { findNavController().popBackStack() }
        val window = requireActivity().window
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        val light = !UiPrefs.isNight(requireContext())
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = light
    }

    override fun observeData() {
        // 静态页面
    }
}