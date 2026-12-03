package com.watermark.camera.ui.watermark

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.watermark.camera.R
import com.watermark.camera.databinding.SheetStatusDetailBinding
import com.watermark.camera.ui.common.Feedback
import com.watermark.camera.util.dimenPx

/**
 * 状态详情小弹层（规范 §4.9）：地址、经纬度、精度、海拔、时间来源、偏差、校准时间；
 * 权限缺失时给出「去设置」。
 */
class StatusDetailSheet : BottomSheetDialogFragment() {

    companion object {
        fun newInstance(rows: List<Pair<String, String>>, showSettings: Boolean): StatusDetailSheet =
            StatusDetailSheet().apply {
                arguments = Bundle().apply {
                    putStringArray(ARG_KEYS, rows.map { it.first }.toTypedArray())
                    putStringArray(ARG_VALUES, rows.map { it.second }.toTypedArray())
                    putBoolean(ARG_SETTINGS, showSettings)
                }
            }

        private const val ARG_KEYS = "detail_keys"
        private const val ARG_VALUES = "detail_values"
        private const val ARG_SETTINGS = "show_settings"
    }

    private var _binding: SheetStatusDetailBinding? = null
    private val binding get() = _binding!!

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, R.style.Theme_WM_BottomSheetDialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = SheetStatusDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val keys = arguments?.getStringArray(ARG_KEYS) ?: emptyArray()
        val values = arguments?.getStringArray(ARG_VALUES) ?: emptyArray()
        val showSettings = arguments?.getBoolean(ARG_SETTINGS) ?: false
        binding.statusDetailRows.removeAllViews()
        keys.forEachIndexed { index, key ->
            binding.statusDetailRows.addView(buildRow(key, values.getOrElse(index) { "" }))
        }
        binding.btnStatusDetailSettings.visibility = if (showSettings) View.VISIBLE else View.GONE
        binding.btnStatusDetailSettings.setOnClickListener {
            Feedback.openAppSettings(requireContext())
            dismiss()
        }
    }

    private fun buildRow(label: String, value: String): View {
        val ctx = requireContext()
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = requireContext().dimenPx(R.dimen.status_detail_row_min)
        }
        row.addView(TextView(ctx).apply {
            text = label
            setTextAppearance(R.style.TextAppearance_WM_Secondary)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_var))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })
        row.addView(TextView(ctx).apply {
            text = value.ifBlank { getString(R.string.status_detail_unknown) }
            setTextAppearance(R.style.TextAppearance_WM_Body)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ).apply { marginStart = requireContext().dimenPx(R.dimen.space_4) }
        })
        return row
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}