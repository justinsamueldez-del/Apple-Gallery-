package com.example.glassgallery

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.text.format.Formatter
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.MarginPageTransformer
import androidx.viewpager2.widget.ViewPager2
import com.example.glassgallery.data.AppPrefs
import com.example.glassgallery.data.LibraryBuilder
import com.example.glassgallery.data.MediaRepository
import com.example.glassgallery.databinding.ActivityMainBinding
import com.example.glassgallery.model.Album
import com.example.glassgallery.model.FAVORITES_KEY
import com.example.glassgallery.model.Photo
import com.example.glassgallery.ui.AlbumAdapter
import com.example.glassgallery.ui.LibraryAdapter
import com.example.glassgallery.ui.ViewerAdapter
import com.example.glassgallery.util.GlassStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private enum class Screen { LIBRARY, COLLECTIONS, ALBUM_DETAIL, SEARCH }

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: AppPrefs

    private var allPhotos: List<Photo> = emptyList()
    private var screen = Screen.LIBRARY
    private var currentAlbumKey: String? = null
    private var currentAlbumTitle: String = ""
    private var currentPhotos: List<Photo> = emptyList()
    private var loadJob: Job? = null
    private var scrollToTopOnCommit = false

    private var spanCount = 3
    private var pinchScale = 1f

    private var selectionMode = false
    private val selectedIds = LinkedHashSet<Long>()

    private var viewerPhotos: List<Photo> = emptyList()
    private var chromeVisible = true

    private val gridManager by lazy { GridLayoutManager(this, spanCount) }
    private val albumManager by lazy { GridLayoutManager(this, 2) }

    private val libraryAdapter = LibraryAdapter(
        spanProvider = { spanCount },
        onClick = { photo -> onPhotoClicked(photo) },
        onLongClick = { photo -> onPhotoLongClicked(photo) }
    )
    private val albumAdapter = AlbumAdapter { album -> openAlbum(album) }
    private val viewerAdapter = ViewerAdapter(
        onTap = { toggleViewerChrome() },
        onDrag = { dy -> onViewerDrag(dy) },
        onDismiss = { closeViewer() }
    )

    // ---------- Permission + delete launchers ----------

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshAccess() }

    private val deleteLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            hideViewerNow()
            if (selectionMode) exitSelection()
            loadMedia()
        }
    }

    // ---------- Pinch to change the number of columns ----------

    private val pinchDetector by lazy {
        ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    if (binding.recycler.adapter !== libraryAdapter) return false
                    pinchScale *= detector.scaleFactor
                    if (pinchScale > 1.3f) {
                        changeColumns(spanCount - 1)
                        pinchScale = 1f
                    } else if (pinchScale < 0.77f) {
                        changeColumns(spanCount + 1)
                        pinchScale = 1f
                    }
                    return true
                }

                override fun onScaleEnd(detector: ScaleGestureDetector) {
                    pinchScale = 1f
                }
            }
        )
    }

    private val pinchListener = object : RecyclerView.OnItemTouchListener {
        override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
            pinchDetector.onTouchEvent(e)
            return false
        }

        override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {}
        override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}
    }

    // ---------- Lifecycle ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = AppPrefs(this)
        spanCount = prefs.columns
        libraryAdapter.setFavorites(prefs.favoriteIds())

        setupRecycler()
        setupGlass()
        setupInsets()
        setupClicks()
        setupSearch()
        setupViewer()
        setupBackButton()
        updateChrome()

        if (!hasAccess()) permissionLauncher.launch(neededPermissions())
    }

    override fun onResume() {
        super.onResume()
        refreshAccess()
    }

    // ---------- Setup ----------

    private fun setupRecycler() {
        binding.recycler.apply {
            setHasFixedSize(true)
            itemAnimator = null // fewer animations = smoother on mid-range GPUs
            setItemViewCacheSize(30)
            addOnItemTouchListener(pinchListener)
        }
        gridManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int =
                if (binding.recycler.adapter === libraryAdapter && libraryAdapter.isHeader(position)) {
                    gridManager.spanCount
                } else {
                    1
                }
        }
        gridManager.spanSizeLookup.setSpanIndexCacheEnabled(true)
    }

    private fun setupGlass() {
        // Tell each glass view which container to look through
        binding.glassHeader.bind(binding.contentContainer)
        binding.glassNav.bind(binding.contentContainer)
        binding.glassSearch.bind(binding.contentContainer)
        // Then apply the look (edit the numbers in GlassStyle.kt)
        GlassStyle.apply(binding.glassHeader, 44f)
        GlassStyle.apply(binding.glassNav, 64f)
        GlassStyle.apply(binding.glassSearch, 64f)
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val top = bars.top + dp(12)
            val bottomInset = maxOf(bars.bottom, ime.bottom)
            val navBottom = bottomInset + dp(16)

            binding.glassHeader.setTopMargin(top)
            binding.headerTitle.setTopMargin(top)
            binding.btnSelect.setTopMargin(top)
            binding.searchPanel.setTopMargin(top)

            binding.glassNav.setBottomMargin(navBottom)
            binding.navButtons.setBottomMargin(navBottom)
            binding.selectionButtons.setBottomMargin(navBottom)
            binding.glassSearch.setBottomMargin(navBottom)
            binding.searchIcon.setBottomMargin(navBottom)

            binding.recycler.updatePadding(
                top = top + dp(56) + dp(12),
                bottom = navBottom + dp(64) + dp(12)
            )
            binding.viewerTop.updatePadding(top = bars.top + dp(8))
            binding.viewerBottom.updatePadding(bottom = bars.bottom + dp(8))
            insets
        }
    }

    private fun setupClicks() {
        binding.tabPhotos.setOnClickListener { showLibrary() }
        binding.tabAlbums.setOnClickListener { showCollections() }
        binding.searchIcon.setOnClickListener { openSearch() }
        binding.headerTitle.setOnClickListener { scrollToTop() }

        binding.btnSelect.setOnClickListener {
            if (selectionMode) {
                exitSelection()
                updateChrome()
            } else {
                enterSelection(null)
            }
        }

        binding.selShare.setOnClickListener { share(selectedPhotos().map { it.uri }) }
        binding.selFavorite.setOnClickListener { favoriteSelected() }
        binding.selDelete.setOnClickListener { requestDelete(selectedPhotos().map { it.uri }) }

        binding.stateButton.setOnClickListener {
            if (shouldShowRequestPermissionRationale(Manifest.permission.READ_MEDIA_IMAGES)) {
                permissionLauncher.launch(neededPermissions())
            } else {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", packageName, null)
                    )
                )
            }
        }
    }

    private fun setupSearch() {
        binding.searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (screen == Screen.SEARCH) {
                    scrollToTopOnCommit = true
                    runSearch()
                }
            }
        })
        binding.searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                WindowCompat.getInsetsController(window, binding.searchInput)
                    .hide(WindowInsetsCompat.Type.ime())
                true
            } else {
                false
            }
        }
        binding.searchCancel.setOnClickListener { closeSearch() }
    }

    private fun setupViewer() {
        binding.pager.adapter = viewerAdapter
        binding.pager.offscreenPageLimit = 1
        binding.pager.setPageTransformer(MarginPageTransformer(dp(16)))
        binding.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateViewerInfo(position)
            }
        })

        binding.viewerClose.setOnClickListener { closeViewer() }
        binding.viewerShare.setOnClickListener {
            currentViewerPhoto()?.let { share(listOf(it.uri)) }
        }
        binding.viewerFav.setOnClickListener {
            currentViewerPhoto()?.let { photo ->
                prefs.toggle(photo.id)
                updateViewerInfo(binding.pager.currentItem)
                onFavoritesChanged()
            }
        }
        binding.viewerInfo.setOnClickListener { currentViewerPhoto()?.let { showInfo(it) } }
        binding.viewerDelete.setOnClickListener {
            currentViewerPhoto()?.let { requestDelete(listOf(it.uri)) }
        }
    }

    private fun setupBackButton() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    binding.viewerRoot.isVisible -> closeViewer()
                    selectionMode -> {
                        exitSelection()
                        updateChrome()
                    }
                    screen == Screen.SEARCH -> closeSearch()
                    screen == Screen.ALBUM_DETAIL -> showCollections()
                    screen == Screen.COLLECTIONS -> showLibrary()
                    else -> finish()
                }
            }
        })
    }

    // ---------- Permission ----------

    private fun neededPermissions(): Array<String> {
        val list = mutableListOf(Manifest.permission.READ_MEDIA_IMAGES)
        if (Build.VERSION.SDK_INT >= 34) {
            list.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        }
        return list.toTypedArray()
    }

    private fun hasAccess(): Boolean = neededPermissions().any {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun refreshAccess() {
        if (hasAccess()) {
            loadMedia()
        } else {
            val canAskAgain =
                shouldShowRequestPermissionRationale(Manifest.permission.READ_MEDIA_IMAGES)
            showState(
                "Allow photo access to see your gallery.",
                if (canAskAgain) "Allow access" else "Open settings"
            )
        }
    }

    // ---------- Loading + rendering ----------

    private fun loadMedia() {
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            allPhotos = withContext(Dispatchers.IO) {
                MediaRepository.loadPhotos(this@MainActivity)
            }
            renderScreen()
        }
    }

    private fun renderScreen() {
        when (screen) {
            Screen.LIBRARY -> {
                showGrid(allPhotos, grouped = true)
                updateEmpty(allPhotos.isEmpty(), "No photos yet.")
            }
            Screen.COLLECTIONS -> {
                val albums = MediaRepository.buildAlbums(allPhotos, prefs.favoriteIds())
                display(albumAdapter, albumManager)
                albumAdapter.submitList(albums) { applyScrollReset() }
                updateEmpty(albums.isEmpty(), "No albums yet.")
            }
            Screen.ALBUM_DETAIL -> {
                val key = currentAlbumKey
                val isFav = key == FAVORITES_KEY
                val photos = if (isFav) {
                    allPhotos.filter { prefs.isFavorite(it.id) }
                } else {
                    allPhotos.filter { it.album == key }
                }
                showGrid(photos, grouped = true)
                updateEmpty(
                    photos.isEmpty(),
                    if (isFav) "No favorites yet.\nTap the heart on a photo." else "No photos in this album."
                )
            }
            Screen.SEARCH -> runSearch()
        }
        updateChrome()
    }

    private fun showGrid(photos: List<Photo>, grouped: Boolean) {
        currentPhotos = photos
        display(libraryAdapter, gridManager)
        libraryAdapter.setFavorites(prefs.favoriteIds())
        libraryAdapter.submitList(LibraryBuilder.build(photos, grouped)) { applyScrollReset() }
    }

    private fun display(adapter: RecyclerView.Adapter<*>, manager: GridLayoutManager) {
        if (binding.recycler.layoutManager !== manager) binding.recycler.layoutManager = manager
        if (binding.recycler.adapter !== adapter) binding.recycler.adapter = adapter
    }

    private fun applyScrollReset() {
        if (scrollToTopOnCommit) {
            binding.recycler.scrollToPosition(0)
            scrollToTopOnCommit = false
        }
    }

    private fun scrollToTop() {
        val first = gridManager.findFirstVisibleItemPosition()
        if (first > 60) binding.recycler.scrollToPosition(20)
        binding.recycler.smoothScrollToPosition(0)
    }

    private fun updateEmpty(isEmpty: Boolean, message: String) {
        if (isEmpty) showState(message, null) else binding.statePanel.visibility = View.GONE
    }

    private fun showState(message: String, buttonText: String?) {
        binding.statePanel.visibility = View.VISIBLE
        binding.stateText.text = message
        binding.stateButton.visibility = if (buttonText == null) View.GONE else View.VISIBLE
        if (buttonText != null) binding.stateButton.text = buttonText
    }

    // ---------- Screens ----------

    private fun showLibrary() {
        if (selectionMode) exitSelection()
        screen = Screen.LIBRARY
        currentAlbumKey = null
        scrollToTopOnCommit = true
        renderScreen()
    }

    private fun showCollections() {
        if (selectionMode) exitSelection()
        screen = Screen.COLLECTIONS
        currentAlbumKey = null
        scrollToTopOnCommit = true
        renderScreen()
    }

    private fun openAlbum(album: Album) {
        screen = Screen.ALBUM_DETAIL
        currentAlbumKey = album.key
        currentAlbumTitle = album.title
        scrollToTopOnCommit = true
        renderScreen()
    }

    private fun updateChrome() {
        val searching = screen == Screen.SEARCH
        val gridScreen = screen == Screen.LIBRARY || screen == Screen.ALBUM_DETAIL
        val showNav = !searching && !selectionMode

        binding.glassHeader.isVisible = !searching
        binding.headerTitle.isVisible = !searching
        binding.btnSelect.isVisible = gridScreen && !searching
        binding.searchPanel.isVisible = searching

        binding.glassNav.isVisible = !searching
        binding.navButtons.isVisible = showNav
        binding.selectionButtons.isVisible = selectionMode && !searching
        binding.glassSearch.isVisible = showNav
        binding.searchIcon.isVisible = showNav

        binding.tabPhotos.alpha = if (screen == Screen.LIBRARY) 1f else 0.55f
        binding.tabAlbums.alpha =
            if (screen == Screen.COLLECTIONS || screen == Screen.ALBUM_DETAIL) 1f else 0.55f

        binding.btnSelect.text = if (selectionMode) "Cancel" else "Select"
        binding.headerTitle.text = when {
            selectionMode -> if (selectedIds.isEmpty()) "Select Items" else "${selectedIds.size} Selected"
            screen == Screen.LIBRARY -> "Library"
            screen == Screen.COLLECTIONS -> "Collections"
            screen == Screen.ALBUM_DETAIL -> currentAlbumTitle
            else -> ""
        }
    }

    // ---------- Pinch columns ----------

    private fun changeColumns(newSpan: Int) {
        val n = newSpan.coerceIn(2, 6)
        if (n == spanCount) return
        spanCount = n
        prefs.columns = n
        gridManager.spanCount = n
        libraryAdapter.notifyLayoutChanged()
        binding.recycler.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    // ---------- Search ----------

    private fun openSearch() {
        if (selectionMode) exitSelection()
        screen = Screen.SEARCH
        binding.searchInput.setText("")
        scrollToTopOnCommit = true
        renderScreen()
        binding.searchInput.requestFocus()
        WindowCompat.getInsetsController(window, binding.searchInput)
            .show(WindowInsetsCompat.Type.ime())
    }

    private fun closeSearch() {
        WindowCompat.getInsetsController(window, binding.searchInput)
            .hide(WindowInsetsCompat.Type.ime())
        binding.searchInput.clearFocus()
        screen = Screen.LIBRARY
        scrollToTopOnCommit = true
        renderScreen()
    }

    private fun runSearch() {
        val q = binding.searchInput.text?.toString().orEmpty().trim().lowercase()
        if (q.isEmpty()) {
            currentPhotos = emptyList()
            display(libraryAdapter, gridManager)
            libraryAdapter.submitList(emptyList())
            showState("Search by month, year, album or file name.\nTry: december, 2026, camera", null)
            return
        }
        val tokens = q.split(" ").filter { it.isNotBlank() }
        val results = allPhotos.filter { p -> tokens.all { p.searchKey.contains(it) } }
        showGrid(results, grouped = false)
        updateEmpty(results.isEmpty(), "No results for \"$q\"")
    }

    // ---------- Selection ----------

    private fun enterSelection(firstId: Long?) {
        selectionMode = true
        selectedIds.clear()
        if (firstId != null) selectedIds.add(firstId)
        libraryAdapter.setSelection(true, selectedIds)
        updateChrome()
    }

    private fun exitSelection() {
        selectionMode = false
        selectedIds.clear()
        libraryAdapter.setSelection(false, selectedIds)
    }

    private fun selectedPhotos(): List<Photo> {
        val ids = selectedIds
        return allPhotos.filter { ids.contains(it.id) }
    }

    private fun onPhotoClicked(photo: Photo) {
        if (selectionMode) {
            if (!selectedIds.add(photo.id)) selectedIds.remove(photo.id)
            libraryAdapter.setSelection(true, selectedIds)
            updateChrome()
        } else {
            openViewer(photo)
        }
    }

    private fun onPhotoLongClicked(photo: Photo) {
        if (!selectionMode) {
            binding.recycler.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            enterSelection(photo.id)
        }
    }

    private fun favoriteSelected() {
        val ids = selectedIds.toList()
        if (ids.isEmpty()) return
        val allAreFavorite = ids.all { prefs.isFavorite(it) }
        prefs.setFavorite(ids, !allAreFavorite)
        exitSelection()
        onFavoritesChanged()
    }

    private fun onFavoritesChanged() {
        libraryAdapter.setFavorites(prefs.favoriteIds())
        renderScreen()
    }

    // ---------- Share / delete / info ----------

    private fun share(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, uris[0])
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(intent, "Share"))
    }

    private fun requestDelete(uris: List<Uri>) {
        if (uris.isEmpty()) return
        try {
            val pending = MediaStore.createDeleteRequest(contentResolver, uris)
            deleteLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
        } catch (e: Exception) {
            Toast.makeText(this, "Couldn't delete these photos", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showInfo(p: Photo) {
        val date = ZonedDateTime.ofInstant(Instant.ofEpochMilli(p.dateMillis), ZoneId.systemDefault())
            .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
        val megapixels = p.width.toLong() * p.height.toLong() / 1_000_000.0
        val message = "Name: ${p.name}\n" +
            "Album: ${p.album}\n" +
            "Date: $date\n" +
            "Size: ${Formatter.formatShortFileSize(this, p.sizeBytes)}\n" +
            "Resolution: ${p.width} x ${p.height} (${"%.1f".format(megapixels)} MP)"
        AlertDialog.Builder(this)
            .setTitle("Info")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    // ---------- Full screen viewer ----------

    private fun currentViewerPhoto(): Photo? = viewerPhotos.getOrNull(binding.pager.currentItem)

    private fun openViewer(photo: Photo) {
        val index = currentPhotos.indexOfFirst { it.id == photo.id }
        if (index < 0) return
        viewerPhotos = currentPhotos
        chromeVisible = true

        binding.viewerTop.animate().cancel()
        binding.viewerBottom.animate().cancel()
        binding.viewerTop.alpha = 1f
        binding.viewerBottom.alpha = 1f
        binding.viewerTop.isVisible = true
        binding.viewerBottom.isVisible = true
        binding.viewerRoot.setBackgroundColor(Color.BLACK)
        binding.viewerRoot.alpha = 0f
        binding.viewerRoot.isVisible = true

        viewerAdapter.setPhotos(viewerPhotos)
        binding.pager.setCurrentItem(index, false)
        updateViewerInfo(index)
        binding.viewerRoot.animate().alpha(1f).setDuration(180).start()
    }

    private fun closeViewer() {
        binding.viewerRoot.animate().alpha(0f).setDuration(160).withEndAction {
            hideViewerNow()
        }.start()
    }

    private fun hideViewerNow() {
        binding.viewerRoot.animate().cancel()
        binding.viewerRoot.isVisible = false
        binding.viewerRoot.alpha = 1f
        viewerAdapter.setPhotos(emptyList())
        viewerPhotos = emptyList()
    }

    private fun toggleViewerChrome() {
        chromeVisible = !chromeVisible
        for (bar in listOf(binding.viewerTop, binding.viewerBottom)) {
            bar.animate().cancel()
            if (chromeVisible) {
                bar.isVisible = true
                bar.animate().alpha(1f).setDuration(150).start()
            } else {
                bar.animate().alpha(0f).setDuration(150).withEndAction { bar.isVisible = false }.start()
            }
        }
    }

    private fun onViewerDrag(dy: Float) {
        val progress = (dy / (resources.displayMetrics.heightPixels * 0.5f)).coerceIn(0f, 1f)
        val alpha = (255 * (1f - progress * 0.85f)).toInt()
        binding.viewerRoot.setBackgroundColor(Color.argb(alpha, 0, 0, 0))
        val chromeAlpha = if (chromeVisible) (1f - progress * 4f).coerceIn(0f, 1f) else 0f
        binding.viewerTop.alpha = chromeAlpha
        binding.viewerBottom.alpha = chromeAlpha
    }

    private fun updateViewerInfo(position: Int) {
        val p = viewerPhotos.getOrNull(position) ?: return
        val zoned = ZonedDateTime.ofInstant(Instant.ofEpochMilli(p.dateMillis), ZoneId.systemDefault())
        binding.viewerDate.text =
            zoned.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault()))
        binding.viewerTime.text = zoned.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        val fav = prefs.isFavorite(p.id)
        binding.viewerFav.setImageResource(if (fav) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline)
        binding.viewerFav.setColorFilter(if (fav) ContextCompat.getColor(this, R.color.danger) else Color.WHITE)
    }

    // ---------- Helpers ----------

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}

private fun View.setTopMargin(px: Int) {
    val lp = layoutParams as ViewGroup.MarginLayoutParams
    lp.topMargin = px
    layoutParams = lp
}

private fun View.setBottomMargin(px: Int) {
    val lp = layoutParams as ViewGroup.MarginLayoutParams
    lp.bottomMargin = px
    layoutParams = lp
}
