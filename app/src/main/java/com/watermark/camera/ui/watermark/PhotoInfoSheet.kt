package com.watermark.camera.ui.watermark

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.watermark.camera.R
import com.watermark.camera.databinding.SheetPhotoInfoBinding
import com.watermark.camera.util.Motion
import com.watermark.camera.util.dimenPx

/**
 * 照片信息抽屉（规范 §7.4）。
 * 基本字段按顺序展示；证据细节默认折叠，点开展开 220ms。
 */
class PhotoInfoSheet : BottomSheetDialogFragment() {

    companion object {
        fun newInstance(
            rows: List<Pair<String, String>>,
            evidence: List<Pair<String, String>>
        ): PhotoInfoSheet = PhotoInfoSheet().apply {
            arguments = Bundle().apply {
                putStringArray(ARG_KEYS, rows.map { it.first }.toTypedArray())
                putStringArray(ARG_VALUES, rows.map { it.second }.toTypedArray())
                putStringArray(EV_KEYS, evidence.map { it.first }.toTypedArray())
                putStringArray(EV_VALUES, evidence.map { it.second }.toTypedArray())
            }
        }

        private const val ARG_KEYS = "info_keys"
        private const val ARG_VALUES = "info_values"
        private const val EV_KEYS = "evidence_keys"
        private const val EV_VALUES = "evidence_values"
    }

    private var _binding: SheetPhotoInfoBinding? = null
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
        _binding = SheetPhotoInfoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val keys = arguments?.getStringArray(ARG_KEYS) ?: emptyArray()
        val values = arguments?.getStringArray(ARG_VALUES) ?: emptyArray()
        val evKeys = arguments?.getStringArray(EV_KEYS) ?: emptyArray()
        val evValues = arguments?.getStringArray(EV_VALUES) ?: emptyArray()

        binding.infoRows.removeAllViews()
        keys.forEachIndexed { index, key ->
            binding.infoRows.addView(buildRow(key, values.getOrElse(index) { "" }))
        }
        binding.evidenceRows.removeAllViews()
        evKeys.forEachIndexed { index, key ->
            binding.evidenceRows.addView(buildRow(key, evValues.getOrElse(index) { "" }))
        }

        binding.evidenceToggle.setOnClickListener {
            val expanded = binding.evidenceRows.visibility == View.VISIBLE
            if (expanded) {
                binding.evidenceRows.visibility = View.GONE
            } else {
                binding.evidenceRows.visibility = View.VISIBLE
            }
            val target = if (expanded) 0f else 90f
            binding.ivEvidenceChevron.animate()
                .rotation(target)
                .setDuration(Motion.duration(requireContext(), R.integer.motion_medium))
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun buildRow(label: String, value: String): View {
        val ctx = requireContext()
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = requireContext().dimenPx(R.dimen.settings_row_min)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, requireContext().dimenPx(R.dimen.space_2), 0, requireContext().dimenPx(R.dimen.space_2))
        }
        row.addView(TextView(ctx).apply {
            text = label
            setTextAppearance(R.style.TextAppearance_WM_Caption)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_var))
        })
        row.addView(TextView(ctx).apply {
            text = value.ifBlank { getString(R.string.status_detail_unknown) }
            setTextAppearance(R.style.TextAppearance_WM_Body)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
        })
        return row
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}