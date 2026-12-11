package com.watermark.camera.ui.gallery

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.watermark.camera.R
import com.watermark.camera.databinding.FragmentGalleryBinding
import com.watermark.camera.ui.camera.CameraFragment
import com.watermark.camera.ui.common.BaseFragment
import com.watermark.camera.ui.common.Feedback
import com.watermark.camera.util.Motion
import com.watermark.camera.util.applyBottomInset
import com.watermark.camera.util.UiPrefs
import com.watermark.camera.util.dimenPx
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 相册（规范 §6）：日期分组、多选、删除撤销、搜索、快速滚动。
 */
@AndroidEntryPoint
class GalleryFragment : BaseFragment<FragmentGalleryBinding>() {

    private val viewModel: GalleryViewModel by viewModels()
    private lateinit var adapter: GalleryAdapter
    private var layoutManager: GridLayoutManager? = null
    private var permissionRequested = false
    private var searchOpen = false
    private var deleteCommit: Runnable? = null
    private var fastScrollHide: Runnable? = null
    private var undoBar: Snackbar? = null
    private val handler = Handler(Looper.getMainLooper())

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasMediaAccess()) {
            binding.galleryPermissionBanner.isVisible = false
            viewModel.refresh()
        } else {
            binding.galleryPermissionBanner.isVisible = true
        }
    }

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (searchOpen) {
                closeSearch()
            } else {
                isEnabled = false
                requireActivity().onBackPressedDispatcher.onBackPressed()
            }
        }
    }

    override fun inflateBinding(
        inflater: LayoutInflater,
        container: ViewGroup?
    ): FragmentGalleryBinding = FragmentGalleryBinding.inflate(inflater, container, false)

    override fun initViews() {
        applyInsets()
        setupRecycler()
        setupTopBar()
        setupSelection()
        setupFastScroll()
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backCallback)
        ensureMediaPermission()
        applySystemBarIcons()
    }

    override fun observeData() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.items.collect { items ->
                        android.util.Log.i(
                            "WMDBG",
                            "items=${items.size} loading=${viewModel.isLoading.value} " +
                                "adapterCount=${if (this@GalleryFragment::adapter.isInitialized) adapter.itemCount else -1} " +
                                "rvAdapter=${binding.recyclerView.adapter != null} " +
                                "lm=${binding.recyclerView.layoutManager != null}"
                        )
                        adapter.submitList(items)
                        val empty = items.isEmpty() && !viewModel.isLoading.value
                        binding.layoutEmpty.isVisible = empty
                        binding.recyclerView.isVisible = !empty
                    }
                }
                launch {
                    viewModel.isLoading.collect { loading ->
                        binding.galleryProgress.isVisible = loading
                    }
                }
                launch {
                    viewModel.isMultiSelectMode.collect { multi ->
                        adapter.setMultiSelect(multi)
                        binding.selectionTopBar.isVisible = multi
                        binding.galleryTitleBar.isVisible = !multi
                        binding.selectionActions.isVisible = multi
                        if (!multi) viewModel.clearSelection()
                    }
                }
                launch {
                    viewModel.selectedUris.collect { selected ->
                        binding.tvSelectedCount.text =
                            getString(R.string.gallery_selected_count, selected.size)
                        val count = selected.size
                        binding.btnCollageAction.isEnabled = count in 2..9
                        binding.btnCollageAction.alpha = if (count in 2..9) 1f else 0.38f
                        binding.btnShareAction.isEnabled = count > 0
                        binding.btnShareAction.alpha = if (count > 0) 1f else 0.38f
                        binding.btnDeleteAction.isEnabled = count > 0
                        binding.btnDeleteTop.isEnabled = count > 0
                    }
                }
                launch {
                    viewModel.columns.collect { applyColumns(it) }
                }
                launch {
                    viewModel.undoAvailable.collect { pending ->
                        if (!pending.isNullOrEmpty()) showUndoBar(pending.size)
                    }
                }
                launch {
                    viewModel.event.collect { event -> event?.let { handleEvent(it) } }
                }
                launch {
                    viewModel.message.collect { message ->
                        message?.let {
                            Feedback.light(binding.root, it)
                            viewModel.consumeMessage()
                        }
                    }
                }
            }
        }
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.galleryRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
        binding.galleryTopBar.updatePadding(top = bars.top, left = bars.left, right = bars.right)
        binding.selectionActions.applyBottomInset(
            requireContext().dimenPx(R.dimen.gallery_multi_bar),
            bars.bottom
        )
            insets
        }
        ViewCompat.requestApplyInsets(binding.galleryRoot)
    }

    private fun applySystemBarIcons() {
        val window = requireActivity().window
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        val light = !UiPrefs.isNight(requireContext())
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = light
    }

    private fun setupRecycler() {
        adapter = GalleryAdapter(
            onPhotoClick = { uri ->
                if (viewModel.isMultiSelectMode.value) {
                    viewModel.toggleSelection(uri)
                } else {
                    viewModel.openPhotoDetail(uri)
                }
            },
            onPhotoLongPress = { uri ->
                if (!viewModel.isMultiSelectMode.value) {
                    viewModel.toggleMultiSelectMode()
                }
                viewModel.toggleSelection(uri)
            }
        )
        binding.recyclerView.adapter = adapter
        applyColumns(viewModel.columns.value)
        binding.recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                val lm = layoutManager ?: return
                if (lm.findLastVisibleItemPosition() >= adapter.itemCount - 6) {
                    viewModel.loadMore()
                }
            }
        })
    }

    private fun applyColumns(pref: Int) {
        val columns = if (pref > 0) pref else autoColumns()
        val lm = layoutManager ?: GridLayoutManager(requireContext(), columns).also {
            layoutManager = it
            binding.recyclerView.layoutManager = it
        }
        if (lm.spanCount != columns) lm.spanCount = columns
        lm.spanSizeLookup = adapter.spanSizeLookup(columns)
        binding.recyclerView.doOnLayout {
            val width = binding.recyclerView.width -
                binding.recyclerView.paddingLeft - binding.recyclerView.paddingRight
            if (width <= 0) return@doOnLayout
            adapter.cellSizePx = (width / columns).coerceAtLeast(1)
            if (pref <= 0) {
                val recomputed = autoColumns(width)
                if (recomputed != lm.spanCount) {
                    lm.spanCount = recomputed
                    lm.spanSizeLookup = adapter.spanSizeLookup(recomputed)
                    adapter.cellSizePx = (width / recomputed).coerceAtLeast(1)
                }
            }
        }
    }

    private fun autoColumns(widthPx: Int = 0): Int {
        val width = if (widthPx > 0) widthPx else resources.displayMetrics.widthPixels
        val target = requireContext().dimenPx(R.dimen.gallery_cell_target).coerceAtLeast(1)
        return (width / target).coerceIn(
            resources.getInteger(R.integer.gallery_min_columns),
            resources.getInteger(R.integer.gallery_max_columns)
        )
    }

    private fun setupTopBar() {
        binding.btnGalleryBack.setOnClickListener {
            if (searchOpen) closeSearch() else findNavController().popBackStack()
        }
        binding.btnGallerySearch.setOnClickListener { openSearch() }
        binding.btnSearchClose.setOnClickListener { closeSearch() }
        binding.btnSearchClear.setOnClickListener { binding.etSearch.setText("") }
        binding.etSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                viewModel.setQuery(s?.toString().orEmpty())
            }
        })
        binding.btnGalleryMore.setOnClickListener { showMoreMenu() }
    }

    private fun openSearch() {
        searchOpen = true
        binding.galleryTitleBar.isVisible = false
        binding.searchBar.alpha = 0f
        binding.searchBar.isVisible = true
        binding.searchBar.animate().alpha(1f)
            .setDuration(Motion.duration(requireContext(), R.integer.motion_short)).start()
        binding.etSearch.requestFocus()
        val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
            as? android.view.inputmethod.InputMethodManager
        imm?.showSoftInput(binding.etSearch, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeSearch() {
        searchOpen = false
        binding.searchBar.isVisible = false
        binding.galleryTitleBar.isVisible = !viewModel.isMultiSelectMode.value
        binding.etSearch.setText("")
        val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
            as? android.view.inputmethod.InputMethodManager
        imm?.hideSoftInputFromWindow(binding.etSearch.windowToken, 0)
    }

    private fun showMoreMenu() {
        val popup = PopupMenu(requireContext(), binding.btnGalleryMore)
        popup.menu.add(Menu.NONE, MENU_REFRESH, 0, R.string.action_retry)
        popup.menu.add(Menu.NONE, MENU_COLUMNS, 1, R.string.gallery_columns)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_REFRESH -> viewModel.refresh()
                MENU_COLUMNS -> showColumnPicker()
            }
            true
        }
        popup.show()
    }

    private fun showColumnPicker() {
        val options = (listOf(GalleryViewModel.COLUMNS_AUTO) +
            (GalleryViewModel.MIN_COLUMNS..GalleryViewModel.MAX_COLUMNS).toList())
            .map { if (it == GalleryViewModel.COLUMNS_AUTO) getString(R.string.action_more) + "·自适应" else "$it" }
            .toTypedArray()
        val current = viewModel.columns.value.let {
            if (it == GalleryViewModel.COLUMNS_AUTO) 0 else it - GalleryViewModel.MIN_COLUMNS + 1
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.gallery_columns)
            .setSingleChoiceItems(options, current) { dialog, which ->
                val chosen = if (which == 0) GalleryViewModel.COLUMNS_AUTO
                else which - 1 + GalleryViewModel.MIN_COLUMNS
                viewModel.setColumns(chosen)
                dialog.dismiss()
            }
            .show()
    }

    // region 多选与删除

    private fun setupSelection() {
        binding.btnSelectionClose.setOnClickListener { viewModel.toggleMultiSelectMode() }
        binding.btnSelectAll.setOnClickListener { viewModel.selectAll() }
        binding.btnDeleteTop.setOnClickListener { confirmDelete() }
        binding.btnDeleteAction.setOnClickListener { confirmDelete() }
        binding.btnCollageAction.setOnClickListener {
            val count = viewModel.selectedUris.value.size
            if (count !in 2..9) {
                Feedback.light(binding.root, getString(R.string.gallery_collage_limit))
                return@setOnClickListener
            }
            viewModel.sendSelectionToCollage()
        }
        binding.btnShareAction.setOnClickListener { shareSelected() }
        binding.btnEmptyCapture.setOnClickListener {
            findNavController().popBackStack(R.id.cameraFragment, false)
        }
        binding.btnGalleryPermissionSettings.setOnClickListener {
            Feedback.openAppSettings(requireContext())
        }
    }

    private fun confirmDelete() {
        val count = viewModel.selectedUris.value.size
        if (count <= 0) return
        val seconds = resources.getInteger(R.integer.delete_undo_seconds)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.gallery_delete_title)
            .setMessage(getString(R.string.gallery_delete_message, count, seconds))
            .setPositiveButton(R.string.action_delete) { _, _ -> viewModel.deleteSelected() }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showUndoBar(count: Int) {
        undoBar?.dismiss()
        val bar = Snackbar.make(
            binding.root,
            getString(R.string.gallery_deleted, count),
            Snackbar.LENGTH_INDEFINITE
        )
        bar.setAction(R.string.action_undo) {
            deleteCommit?.let { handler.removeCallbacks(it) }
            deleteCommit = null
            viewModel.undoDelete()
        }
        bar.addCallback(object : Snackbar.Callback() {
            override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                if (event != DISMISS_EVENT_ACTION) {
                    deleteCommit?.let { handler.removeCallbacks(it) }
                    deleteCommit = null
                }
            }
        })
        undoBar = bar
        bar.show()

        val commit = Runnable {
            viewModel.commitPendingDelete()
            deleteCommit = null
        }
        deleteCommit = commit
        handler.postDelayed(commit, resources.getInteger(R.integer.delete_undo_seconds) * 1000L)
    }

    private fun shareSelected() {
        val uris = viewModel.selectedUris.value.toList()
        if (uris.isEmpty()) {
            Feedback.light(binding.root, getString(R.string.gallery_share_limit))
            return
        }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(
                Intent.EXTRA_STREAM,
                ArrayList(uris.map { android.net.Uri.parse(it) })
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(
            Intent.createChooser(intent, getString(R.string.viewer_share_title))
        )
    }

    // endregion

    // region 快速滚动

    // fastScrollTrack 是系统 FrameLayout，无法在它上面 override performClick；
    // 触摸处理里已在 ACTION_UP 主动补发 performClick()，故这里只做说明性抑制（规范 A-07）。
    @SuppressLint("ClickableViewAccessibility")
    private fun setupFastScroll() {
        binding.recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (adapter.itemCount == 0) return
                showFastScroll()
                scheduleFastScrollHide()
            }
        })
        binding.fastScrollTrack.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    val lm = layoutManager ?: return@setOnTouchListener false
                    val ratio = (event.y / binding.fastScrollTrack.height).coerceIn(0f, 1f)
                    val target = (ratio * (adapter.itemCount - 1)).roundToInt()
                    lm.scrollToPositionWithOffset(target, 0)
                    showFastScroll()
                    scheduleFastScrollHide()
                    true
                }
                // 无障碍：TalkBack 需要在抬手时看到标准点击事件（规范 A-07）
                MotionEvent.ACTION_UP -> {
                    v.performClick()
                    false
                }
                else -> false
            }
        }
    }

    private fun showFastScroll() {
        binding.fastScrollTrack.isVisible = true
        val trackH = binding.fastScrollTrack.height
        val thumbH = requireContext().dimenPx(R.dimen.touch_target)
        if (trackH <= 0) return
        val lm = layoutManager ?: return
        val first = lm.findFirstVisibleItemPosition().coerceAtLeast(0)
        val total = adapter.itemCount.coerceAtLeast(1)
        val progress = (first.toFloat() / (total - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
        binding.fastScrollThumb.translationY = progress * (trackH - thumbH)

        val bubble = binding.tvFastScrollDate
        val label = nearestHeaderLabel(first)
        if (label != null) {
            bubble.text = label
            bubble.isVisible = true
            bubble.translationY = progress * (trackH - thumbH) + binding.fastScrollTrack.top
        }
    }

    private fun nearestHeaderLabel(position: Int): String? {
        val items = viewModel.items.value
        for (i in position.coerceAtMost(items.size - 1) downTo 0) {
            val item = items.getOrNull(i)
            if (item is GalleryItem.Header) return item.label
        }
        return null
    }

    private fun scheduleFastScrollHide() {
        fastScrollHide?.let { handler.removeCallbacks(it) }
        val hide = Runnable {
            binding.fastScrollTrack.isVisible = false
            binding.tvFastScrollDate.isVisible = false
        }
        fastScrollHide = hide
        handler.postDelayed(hide, resources.getInteger(R.integer.fastscroll_hide_delay).toLong())
    }

    // endregion

    // region 权限

    private fun mediaPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun hasMediaAccess(): Boolean = mediaPermissions().any {
        ContextCompat.checkSelfPermission(requireContext(), it) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureMediaPermission() {
        if (hasMediaAccess()) return
        if (permissionRequested) {
            binding.galleryPermissionBanner.isVisible = true
            return
        }
        permissionRequested = true
        // 先说明用途再弹系统框（规范 §10.2）
        MaterialAlertDialogBuilder(requireContext())
            .setMessage(R.string.gallery_permission_rationale)
            .setPositiveButton(R.string.gallery_permission_continue) { _, _ ->
                mediaPermissionLauncher.launch(mediaPermissions())
            }
            .setNegativeButton(R.string.action_cancel) { _, _ ->
                binding.galleryPermissionBanner.isVisible = true
            }
            .show()
    }

    // endregion

    private fun handleEvent(event: GalleryEvent) {
        when (event) {
            is GalleryEvent.NavigateToDetail -> {
                val args = Bundle().apply {
                    putString(CameraFragment.ARG_PHOTO_URI, event.uri)
                    putStringArray(CameraFragment.ARG_ALL_URIS, event.allUris.toTypedArray())
                    putBoolean(CameraFragment.ARG_FROM_CAMERA, false)
                }
                runCatching {
                    findNavController().navigate(R.id.action_gallery_to_viewer, args)
                }
                viewModel.consumeEvent()
            }
            is GalleryEvent.SendToCollage -> {
                val args = Bundle().apply {
                    putStringArray(
                        com.watermark.camera.ui.collage.CollageFragment.ARG_URIS,
                        event.uris.toTypedArray()
                    )
                }
                runCatching {
                    findNavController().navigate(R.id.action_gallery_to_collage, args)
                }
                viewModel.consumeEvent()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        deleteCommit?.let { handler.removeCallbacks(it) }
        fastScrollHide?.let { handler.removeCallbacks(it) }
        undoBar = null
    }

    companion object {
        private const val MENU_REFRESH = 1
        private const val MENU_COLUMNS = 2
    }
}
