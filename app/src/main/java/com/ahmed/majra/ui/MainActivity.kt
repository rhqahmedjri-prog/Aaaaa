package com.ahmed.majra.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.os.LocaleListCompat
import androidx.core.view.GravityCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ahmed.majra.MajraApp
import com.ahmed.majra.R
import com.ahmed.majra.config.AppLinks
import com.ahmed.majra.data.AppDatabase
import com.ahmed.majra.data.AppPrefs
import com.ahmed.majra.data.DownloadItem
import com.ahmed.majra.databinding.ActivityMainBinding
import com.ahmed.majra.util.FormatUtils
import com.ahmed.majra.worker.DownloadQueueWorker
import com.google.android.material.snackbar.Snackbar
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private data class QualityOption(
        val label: String,
        val formatExpr: String,
        val sizeBytes: Long
    )

    private lateinit var b: ActivityMainBinding
    private lateinit var prefs: AppPrefs
    private val dao by lazy { AppDatabase.getInstance(this).downloadDao() }
    private lateinit var adapter: DownloadAdapter
    private lateinit var itemTouchHelper: ItemTouchHelper

    private var allItems: List<DownloadItem> = emptyList()
    private var currentFilter: String = "all"
    private var fetchedUrl: String = ""
    private var fetchedTitle: String = ""
    private var qualityOptions: List<QualityOption> = emptyList()

    private val notifPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {}
            prefs.folderTreeUri = uri.toString()
            prefs.folderLabel = uri.lastPathSegment ?: "Selected Folder"
            b.tvFolderPath.text = prefs.folderLabel
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = AppPrefs(this)
        applySavedTheme(prefs.themeMode)
        applySavedLanguage(prefs.language)
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        setupHeaderAndNav()
        setupHomeControls()
        setupHistoryList()
        setupDrawerSettings()
        observeDownloads()
        handleIncomingShare(intent)
        checkLowStorage()
        requestStartupPermissions()
        maybeShowTermsGate()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingShare(intent)
    }

    override fun onResume() {
        super.onResume()
        checkClipboardForLink()
        updateFolderSizeText()
    }

    private fun requestStartupPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    @SuppressLint("BatteryLife")
    private fun openDirectBatteryRequest() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } else {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun setupHeaderAndNav() {
        b.btnMenu.setOnClickListener { b.drawerLayout.openDrawer(GravityCompat.START) }
        updateQuickThemeLabel()
        b.btnQuickTheme.setOnClickListener {
            val next = when (prefs.themeMode) {
                "system" -> "dark"
                "dark" -> "light"
                else -> "system"
            }
            prefs.themeMode = next
            applySavedTheme(next)
            updateQuickThemeLabel()
        }

        b.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    b.homeContainer.visibility = View.VISIBLE
                    b.historyContainer.visibility = View.GONE
                    true
                }
                R.id.nav_history -> {
                    b.homeContainer.visibility = View.GONE
                    b.historyContainer.visibility = View.VISIBLE
                    true
                }
                else -> false
            }
        }
    }

    private fun updateQuickThemeLabel() {
        b.btnQuickTheme.text = when (prefs.themeMode) {
            "dark" -> getString(R.string.opt_dark)
            "light" -> getString(R.string.opt_light)
            else -> getString(R.string.opt_system)
        }
    }

    private fun setupHomeControls() {
        b.btnSearch.setOnClickListener { performSearch() }
        b.etUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch()
                true
            } else false
        }

        b.btnPaste.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty().trim()
            if (text.isNotBlank()) {
                b.etUrl.setText(text)
                b.tvError.visibility = View.GONE
            }
        }

        b.btnClear.setOnClickListener {
            b.etUrl.setText("")
            b.tvError.visibility = View.GONE
            b.previewCard.visibility = View.GONE
            b.tvEmptyState.visibility = View.VISIBLE
        }

        b.swTrim.setOnCheckedChangeListener { _, checked ->
            b.trimContainer.visibility = if (checked) View.VISIBLE else View.GONE
        }

        setDefaultQualities()
        b.btnDownloadNow.setOnClickListener { enqueueCurrentPreview() }
    }

    private fun isArabicLocale(): Boolean = Locale.getDefault().language.startsWith("ar")

    private fun setDefaultQualities() {
        val ar = isArabicLocale()
        qualityOptions = listOf(
            QualityOption(getString(R.string.best_video), "best[ext=mp4]/bestvideo[ext=mp4]+bestaudio[ext=m4a]/best", 0L),
            QualityOption("1080p — ${FormatUtils.qualityDescription(1080, ar)}", "best[height<=1080][ext=mp4]/bestvideo[height<=1080]+bestaudio/best", 0L),
            QualityOption("720p — ${FormatUtils.qualityDescription(720, ar)}", "best[height<=720][ext=mp4]/bestvideo[height<=720]+bestaudio/best", 0L),
            QualityOption("480p — ${FormatUtils.qualityDescription(480, ar)}", "best[height<=480][ext=mp4]/bestvideo[height<=480]+bestaudio/best", 0L),
            QualityOption("360p — ${FormatUtils.qualityDescription(360, ar)}", "best[height<=360][ext=mp4]/bestvideo[height<=360]+bestaudio/best", 0L),
            QualityOption("240p — ${FormatUtils.qualityDescription(240, ar)}", "best[height<=240]/bestvideo[height<=240]+bestaudio/best", 0L),
            QualityOption("144p — ${FormatUtils.qualityDescription(144, ar)}", "best[height<=144]/bestvideo[height<=144]+bestaudio/best", 0L)
        )
        bindQualitySpinner()
    }

    private fun bindQualitySpinner() {
        b.spinnerQuality.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            qualityOptions.map { it.label }
        )
    }

    private fun performSearch() {
        val url = b.etUrl.text.toString().trim()
        if (url.isEmpty()) {
            b.tvError.text = getString(R.string.err_empty_url)
            b.tvError.visibility = View.VISIBLE
            return
        }
        if (!FormatUtils.isValidUrl(url)) {
            b.tvError.text = getString(R.string.err_invalid_url)
            b.tvError.visibility = View.VISIBLE
            return
        }

        b.tvError.visibility = View.GONE
        b.tvEmptyState.visibility = View.GONE
        b.progressFetch.visibility = View.VISIBLE
        b.previewCard.visibility = View.GONE

        lifecycleScope.launch {
            try {
                MajraApp.engineReady.await()
                val info = withContext(Dispatchers.IO) {
                    YoutubeDL.getInstance().getInfo(url)
                }
                fetchedUrl = url
                fetchedTitle = info.title ?: "Majra Media"
                b.etFileName.setText(fetchedTitle)

                val ar = isArabicLocale()
                val formats = info.formats.orEmpty()
                val bestAudioSize = formats
                    .filter { (it.vcodec == "none" || it.vcodec.isNullOrBlank()) && it.fileSize > 0L }
                    .maxOfOrNull { it.fileSize } ?: 0L

                val byHeight = formats
                    .filter { it.height > 0 }
                    .groupBy { it.height }
                    .toSortedMap(compareByDescending { it })

                val dynamicOpts = mutableListOf<QualityOption>()
                for ((h, list) in byHeight) {
                    val bestProg = list.firstOrNull { !it.acodec.isNullOrBlank() && it.acodec != "none" && it.fileSize > 0L }
                    val bestVid = bestProg ?: list.maxByOrNull { it.fileSize }
                    val estSize = when {
                        bestProg != null && bestProg.fileSize > 0L -> bestProg.fileSize
                        bestVid != null && bestVid.fileSize > 0L -> bestVid.fileSize + bestAudioSize
                        else -> 0L
                    }
                    val sizePart = if (estSize > 0L) " • ${FormatUtils.formatBytes(estSize)}" else ""
                    val label = "${h}p — ${FormatUtils.qualityDescription(h, ar)}$sizePart"
                    val expr = "best[height<=$h][ext=mp4]/bestvideo[height<=$h]+bestaudio/best"
                    dynamicOpts.add(QualityOption(label, expr, estSize))
                }

                if (dynamicOpts.isNotEmpty()) {
                    qualityOptions = dynamicOpts
                    bindQualitySpinner()
                } else {
                    setDefaultQualities()
                }

                b.swSubtitles.visibility = View.VISIBLE
                b.previewCard.visibility = View.VISIBLE
            } catch (e: Exception) {
                fetchedUrl = url
                fetchedTitle = "Majra Media"
                b.etFileName.setText(fetchedTitle)
                setDefaultQualities()
                b.swSubtitles.visibility = View.VISIBLE
                b.previewCard.visibility = View.VISIBLE
                Toast.makeText(this@MainActivity, e.message ?: "Info fetch warning", Toast.LENGTH_SHORT).show()
            } finally {
                b.progressFetch.visibility = View.GONE
            }
        }
    }

    private fun enqueueCurrentPreview() {
        val trimOn = b.swTrim.isChecked
        val tFrom = if (trimOn) b.etTrimFrom.text.toString().trim() else ""
        val tTo = if (trimOn) b.etTrimTo.text.toString().trim() else ""

        if (trimOn && (!FormatUtils.isValidTime(tFrom) || !FormatUtils.isValidTime(tTo))) {
            Toast.makeText(this, getString(R.string.err_invalid_time), Toast.LENGTH_SHORT).show()
            return
        }

        val name = b.etFileName.text.toString().trim().ifEmpty { fetchedTitle.ifEmpty { "Majra Media" } }
        val mode = if (b.rbAudio.isChecked) "audio" else "video"
        val selected = qualityOptions.getOrNull(b.spinnerQuality.selectedItemPosition)
        val qLabel = selected?.label ?: "720p"
        val fmtExpr = if (mode == "audio") "" else (selected?.formatExpr ?: "best[ext=mp4]/bestvideo[ext=mp4]+bestaudio[ext=m4a]/best")

        val item = DownloadItem(
            url = fetchedUrl.ifEmpty { b.etUrl.text.toString().trim() },
            title = name,
            mediaType = mode,
            formatId = fmtExpr,
            qualityLabel = qLabel,
            totalSizeBytes = selected?.sizeBytes ?: 0L,
            includeSubtitles = b.swSubtitles.isChecked && b.swSubtitles.visibility == View.VISIBLE,
            trimStart = tFrom,
            trimEnd = tTo,
            sortOrder = 0
        )

        lifecycleScope.launch {
            dao.insert(item)
            DownloadQueueWorker.enqueue(this@MainActivity, prefs.wifiOnly)
            Toast.makeText(this@MainActivity, getString(R.string.added_to_queue), Toast.LENGTH_SHORT).show()
            b.bottomNav.selectedItemId = R.id.nav_history
        }
    }

    private fun setupHistoryList() {
        adapter = DownloadAdapter(
            onOpen = { openFile(it) },
            onShare = { shareFile(it) },
            onCopyUrl = { copyUrl(it.url) },
            onPauseResume = { item ->
                lifecycleScope.launch {
                    when (item.status) {
                        DownloadItem.STATUS_DOWNLOADING, DownloadItem.STATUS_PENDING ->
                            dao.updateStatus(item.id, DownloadItem.STATUS_PAUSED)
                        else -> {
                            dao.resetToPending(item.id)
                            DownloadQueueWorker.enqueue(this@MainActivity, prefs.wifiOnly)
                        }
                    }
                }
            },
            onDelete = { confirmDeleteDialog(it) },
            onStartDrag = { vh -> itemTouchHelper.startDrag(vh) }
        )

        b.rvHistory.layoutManager = LinearLayoutManager(this)
        b.rvHistory.adapter = adapter

        val callback = object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            private val deletePaint = Paint().apply {
                color = ContextCompat.getColor(this@MainActivity, R.color.danger)
            }

            override fun isLongPressDragEnabled(): Boolean = true

            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val from = vh.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                val mutable = adapter.currentList.toMutableList()
                if (from in mutable.indices && to in mutable.indices) {
                    val moved = mutable.removeAt(from)
                    mutable.add(to, moved)
                    adapter.submitList(mutable)
                    lifecycleScope.launch {
                        mutable.forEachIndexed { idx, it -> dao.updateSortOrder(it.id, idx) }
                    }
                    return true
                }
                return false
            }

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                val pos = vh.bindingAdapterPosition
                val item = adapter.currentList.getOrNull(pos) ?: return
                lifecycleScope.launch {
                    dao.deleteById(item.id)
                    Snackbar.make(b.rvHistory, getString(R.string.removed_from_history), Snackbar.LENGTH_LONG)
                        .setAction(getString(R.string.undo)) {
                            lifecycleScope.launch { dao.insert(item) }
                        }.show()
                }
            }

            override fun onChildDraw(
                c: Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder,
                dX: Float, dY: Float, actionState: Int, isCurrentlyActive: Boolean
            ) {
                if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE) {
                    val v = vh.itemView
                    val rect = if (dX > 0) {
                        RectF(v.left.toFloat(), v.top.toFloat(), v.left + dX, v.bottom.toFloat())
                    } else {
                        RectF(v.right + dX, v.top.toFloat(), v.right.toFloat(), v.bottom.toFloat())
                    }
                    c.drawRoundRect(rect, 32f, 32f, deletePaint)

                    val icon = ContextCompat.getDrawable(this@MainActivity, R.drawable.ic_delete)
                    if (icon != null) {
                        val size = icon.intrinsicHeight.coerceAtMost(v.height / 2)
                        val top = v.top + (v.height - size) / 2
                        val margin = 48
                        if (dX > 0) {
                            icon.setBounds(v.left + margin, top, v.left + margin + size, top + size)
                        } else {
                            icon.setBounds(v.right - margin - size, top, v.right - margin, top + size)
                        }
                        icon.draw(c)
                    }
                }
                super.onChildDraw(c, rv, vh, dX, dY, actionState, isCurrentlyActive)
            }
        }
        itemTouchHelper = ItemTouchHelper(callback)
        itemTouchHelper.attachToRecyclerView(b.rvHistory)

        b.etHistorySearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { applyHistoryFilter() }
            override fun afterTextChanged(s: Editable?) {}
        })

        b.chipGroupFilters.setOnCheckedStateChangeListener { _, checkedIds ->
            currentFilter = when (checkedIds.firstOrNull()) {
                R.id.chipActive -> "active"
                R.id.chipCompleted -> "completed"
                R.id.chipVideo -> "video"
                R.id.chipAudio -> "audio"
                else -> "all"
            }
            applyHistoryFilter()
        }

        b.btnClearCompleted.setOnClickListener {
            lifecycleScope.launch { dao.deleteCompleted() }
        }
    }

    private fun observeDownloads() {
        lifecycleScope.launch {
            dao.observeAll().collect { list ->
                allItems = list
                applyHistoryFilter()
            }
        }
    }

    private fun applyHistoryFilter() {
        val q = b.etHistorySearch.text.toString().trim().lowercase()
        val filtered = allItems.filter { it ->
            val matchFilter = when (currentFilter) {
                "active" -> it.status in listOf(DownloadItem.STATUS_PENDING, DownloadItem.STATUS_DOWNLOADING, DownloadItem.STATUS_PAUSED)
                "completed" -> it.status == DownloadItem.STATUS_COMPLETED
                "video" -> it.mediaType == "video"
                "audio" -> it.mediaType == "audio"
                else -> true
            }
            val matchQuery = q.isEmpty() || it.title.lowercase().contains(q)
            matchFilter && matchQuery
        }
        adapter.submitList(filtered)
    }

    private fun setupDrawerSettings() {
        b.tvFolderPath.text = prefs.folderLabel
        b.swAutoSort.isChecked = prefs.autoSort
        b.swScanGallery.isChecked = prefs.scanGallery
        b.swEmbedCover.isChecked = prefs.embedCover
        b.swRememberQuality.isChecked = prefs.rememberQuality
        b.swWifiOnly.isChecked = prefs.wifiOnly

        b.swAutoSort.setOnCheckedChangeListener { _, v -> prefs.autoSort = v }
        b.swScanGallery.setOnCheckedChangeListener { _, v -> prefs.scanGallery = v }
        b.swEmbedCover.setOnCheckedChangeListener { _, v -> prefs.embedCover = v }
        b.swRememberQuality.setOnCheckedChangeListener { _, v -> prefs.rememberQuality = v }
        b.swWifiOnly.setOnCheckedChangeListener { _, v -> prefs.wifiOnly = v }

        b.btnBrowseFolder.setOnClickListener { folderPicker.launch(null) }
        b.btnSettingTheme.setOnClickListener { showThemeDialog() }
        b.btnSettingLang.setOnClickListener { showLanguageDialog() }
        b.btnSettingSpeed.setOnClickListener { showSpeedDialog() }
        b.btnSettingConcurrency.setOnClickListener { showConcurrencyDialog() }
        b.btnSettingBattery.setOnClickListener { openDirectBatteryRequest() }

        b.btnUpdateEngine.setOnClickListener {
            Toast.makeText(this, getString(R.string.engine_updating), Toast.LENGTH_SHORT).show()
            lifecycleScope.launch {
                try {
                    MajraApp.engineReady.await()
                    withContext(Dispatchers.IO) { YoutubeDL.getInstance().updateYoutubeDL(this@MainActivity) }
                    Toast.makeText(this@MainActivity, getString(R.string.engine_updated), Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, getString(R.string.engine_update_failed, e.message ?: ""), Toast.LENGTH_LONG).show()
                }
            }
        }

        b.btnTerms.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.setting_terms)
                .setMessage(R.string.terms_body)
                .setPositiveButton(R.string.close, null)
                .show()
        }

        b.btnLicenses.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.setting_licenses)
                .setMessage(R.string.licenses_body)
                .setPositiveButton(R.string.close, null)
                .show()
        }

        b.btnAbout.setOnClickListener { showAboutDialog() }
    }

    private fun showThemeDialog() {
        val labels = arrayOf(getString(R.string.opt_system), getString(R.string.opt_dark), getString(R.string.opt_light))
        val keys = arrayOf("system", "dark", "light")
        val checked = keys.indexOf(prefs.themeMode).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.setting_theme)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                prefs.themeMode = keys[which]
                applySavedTheme(keys[which])
                updateQuickThemeLabel()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showLanguageDialog() {
        val labels = arrayOf(getString(R.string.opt_system), getString(R.string.opt_arabic), getString(R.string.opt_english))
        val keys = arrayOf("system", "ar", "en")
        val checked = keys.indexOf(prefs.language).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.setting_language)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                prefs.language = keys[which]
                applySavedLanguage(keys[which])
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showSpeedDialog() {
        val labels = arrayOf(getString(R.string.opt_unlimited), "5M", "2M", "1M")
        val keys = arrayOf("unlimited", "5M", "2M", "1M")
        val checked = keys.indexOf(prefs.speedLimit).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.setting_speed_limit)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                prefs.speedLimit = keys[which]
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showConcurrencyDialog() {
        val labels = arrayOf(getString(R.string.opt_one_by_one), "2", "3")
        val vals = arrayOf(1, 2, 3)
        val checked = vals.indexOf(prefs.concurrency).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.setting_concurrency)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                prefs.concurrency = vals[which]
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showAboutDialog() {
        val options = arrayOf(
            getString(R.string.contact_github),
            getString(R.string.contact_telegram),
            getString(R.string.contact_email)
        )
        AlertDialog.Builder(this)
            .setTitle("${getString(R.string.setting_about)} (v7.1)")
            .setMessage(getString(R.string.developer_name))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openExternalLink(AppLinks.GITHUB_URL)
                    1 -> openExternalLink(AppLinks.TELEGRAM_URL)
                    2 -> {
                        if (AppLinks.EMAIL_ADDRESS.isBlank()) {
                            Toast.makeText(this, R.string.link_not_set, Toast.LENGTH_SHORT).show()
                        } else {
                            startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${AppLinks.EMAIL_ADDRESS}")))
                        }
                    }
                }
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun openExternalLink(url: String) {
        if (url.isBlank()) {
            Toast.makeText(this, R.string.link_not_set, Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private fun confirmDeleteDialog(item: DownloadItem) {
        if (item.status == DownloadItem.STATUS_COMPLETED) {
            val opts = arrayOf(getString(R.string.del_history_only), getString(R.string.del_both))
            AlertDialog.Builder(this)
                .setTitle(R.string.del_title_completed)
                .setItems(opts) { _, which ->
                    lifecycleScope.launch {
                        if (which == 1 && item.filePath.isNotBlank()) {
                            File(item.filePath).delete()
                        }
                        dao.deleteById(item.id)
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        } else {
            AlertDialog.Builder(this)
                .setTitle(R.string.del_title_unfinished)
                .setMessage(R.string.del_unfinished_msg)
                .setPositiveButton(R.string.act_delete) { _, _ ->
                    lifecycleScope.launch { dao.deleteById(item.id) }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun openFile(item: DownloadItem) {
        val file = File(item.filePath)
        if (!file.exists()) {
            Toast.makeText(this, R.string.file_missing, Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        val mime = if (item.mediaType == "audio") "audio/*" else "video/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.act_open)))
    }

    private fun shareFile(item: DownloadItem) {
        val file = File(item.filePath)
        if (!file.exists()) {
            Toast.makeText(this, R.string.file_missing, Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        val mime = if (item.mediaType == "audio") "audio/*" else "video/*"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.act_share)))
    }

    private fun copyUrl(url: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("url", url))
        Toast.makeText(this, R.string.copied_url, Toast.LENGTH_SHORT).show()
    }

    private fun handleIncomingShare(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            if (FormatUtils.isValidUrl(shared)) {
                b.etUrl.setText(shared)
                b.bottomNav.selectedItemId = R.id.nav_home
                performSearch()
            }
        }
    }

    private fun checkClipboardForLink() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
        if (FormatUtils.isValidUrl(text) && text != b.etUrl.text.toString().trim()) {
            b.clipBanner.visibility = View.VISIBLE
            b.btnUseClip.setOnClickListener {
                b.etUrl.setText(text)
                b.clipBanner.visibility = View.GONE
                performSearch()
            }
        } else {
            b.clipBanner.visibility = View.GONE
        }
    }

    private fun checkLowStorage() {
        val free = FormatUtils.getAvailableBytes()
        if (free < 500L * 1024L * 1024L) {
            b.lowStorageBanner.text = getString(R.string.low_storage_warning, FormatUtils.formatBytes(free))
            b.lowStorageBanner.visibility = View.VISIBLE
        } else {
            b.lowStorageBanner.visibility = View.GONE
        }
    }

    private fun updateFolderSizeText() {
        lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                FormatUtils.calculateFolderSize(FormatUtils.getDefaultMajraDir())
            }
            b.tvFolderSize.text = getString(R.string.folder_size_fmt, FormatUtils.formatBytes(bytes))
        }
    }

    private fun maybeShowTermsGate() {
        if (!prefs.termsAccepted) {
            AlertDialog.Builder(this)
                .setTitle(R.string.setting_terms)
                .setMessage(R.string.terms_body)
                .setCancelable(false)
                .setPositiveButton(R.string.accept) { _, _ -> prefs.termsAccepted = true }
                .show()
        }
    }

    private fun applySavedTheme(mode: String) {
        val night = when (mode) {
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(night)
    }

    private fun applySavedLanguage(lang: String) {
        val locales = when (lang) {
            "ar" -> LocaleListCompat.forLanguageTags("ar")
            "en" -> LocaleListCompat.forLanguageTags("en")
            else -> LocaleListCompat.getEmptyLocaleList()
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }
}
