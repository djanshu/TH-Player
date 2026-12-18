package com.techhelperz.thplayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.chip.ChipGroup

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: VideoAdapter
    private lateinit var emptyView: TextView
    private var allVideos: List<VideoItem> = emptyList()
    private var displayed: List<VideoItem> = emptyList()
    private var mode = MODE_ALL
    private var folderFilter: String? = null
    private var query = ""
    private var sortMode = SORT_DATE

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { loadVideos() }

    private val fileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            playSingle(uri, displayName(uri))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppSettings.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_open_url -> { showOpenUrlDialog(); true }
                R.id.action_open_file -> {
                    fileLauncher.launch(arrayOf("video/*", "audio/*")); true
                }
                R.id.action_sort -> { showSortDialog(); true }
                R.id.action_refresh -> { loadVideos(); true }
                R.id.action_music -> {
                    startActivity(Intent(this, MusicActivity::class.java)); true
                }
                R.id.action_settings -> {
                    startActivity(Intent(this, SettingsActivity::class.java)); true
                }
                R.id.action_about -> {
                    startActivity(Intent(this, AboutActivity::class.java)); true
                }
                else -> false
            }
        }

        emptyView = findViewById(R.id.empty)
        val list = findViewById<RecyclerView>(R.id.list)
        adapter = VideoAdapter(this) { item, position ->
            if (item.isFolder) {
                folderFilter = item.folder
                mode = MODE_ALL
                findViewById<ChipGroup>(R.id.chips).check(R.id.chipAll)
                applyFilter()
            } else {
                playFromList(position)
            }
        }
        list.adapter = adapter
        applyViewType(list)

        findViewById<ChipGroup>(R.id.chips).setOnCheckedStateChangeListener { _, ids ->
            mode = when (ids.firstOrNull()) {
                R.id.chipFolders -> MODE_FOLDERS
                R.id.chipRecent -> MODE_RECENT
                else -> MODE_ALL
            }
            if (mode != MODE_ALL) folderFilter = null
            applyFilter()
        }

        findViewById<EditText>(R.id.search).addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim()?.lowercase() ?: ""
                applyFilter()
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNav)
        bottomNav.selectedItemId = R.id.nav_local
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_local -> {
                    folderFilter = null
                    findViewById<ChipGroup>(R.id.chips).check(R.id.chipAll)
                    true
                }
                R.id.nav_folder -> {
                    findViewById<ChipGroup>(R.id.chips).check(R.id.chipFolders)
                    true
                }
                R.id.nav_music -> {
                    startActivity(Intent(this, MusicActivity::class.java))
                    false
                }
                R.id.nav_live -> {
                    startActivity(Intent(this, LiveActivity::class.java))
                    false
                }
                R.id.nav_me -> {
                    startActivity(Intent(this, MeActivity::class.java))
                    false
                }
                else -> false
            }
        }

        ensurePermissionAndLoad()
    }

    override fun onResume() {
        super.onResume()
        if (::adapter.isInitialized) {
            applyViewType(findViewById(R.id.list))
            if (allVideos.isNotEmpty()) applyFilter()
        }
    }

    private fun applyViewType(list: RecyclerView) {
        val type = AppSettings.viewType(this)
        adapter.setViewType(type)
        list.layoutManager = when (type) {
            AppSettings.VIEW_GRID -> GridLayoutManager(this, 2)
            AppSettings.VIEW_SMALL_CARDS -> GridLayoutManager(this, 3)
            else -> LinearLayoutManager(this)
        }
    }

    private fun ensurePermissionAndLoad() {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(this, permission) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            loadVideos()
        } else {
            permissionLauncher.launch(permission)
        }
    }

    private fun loadVideos() {
        Thread {
            val videos = queryVideos()
            runOnUiThread {
                allVideos = videos
                applyFilter()
            }
        }.start()
    }

    private fun queryVideos(): List<VideoItem> {
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT
        )
        val result = mutableListOf<VideoItem>()
        try {
            contentResolver.query(
                collection, projection, null, null,
                MediaStore.Video.Media.DATE_ADDED + " DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val bucketCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = Uri.withAppendedPath(collection, id.toString())
                    result.add(
                        VideoItem(
                            uri = uri,
                            title = cursor.getString(nameCol) ?: "Video",
                            durationMs = cursor.getLong(durCol),
                            sizeBytes = cursor.getLong(sizeCol),
                            dateAddedSec = cursor.getLong(dateCol),
                            folder = if (bucketCol >= 0) {
                                cursor.getString(bucketCol) ?: "Videos"
                            } else "Videos",
                            width = if (widthCol >= 0) cursor.getInt(widthCol) else 0,
                            height = if (heightCol >= 0) cursor.getInt(heightCol) else 0
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun applyFilter() {
        val prefs = getSharedPreferences("playback", MODE_PRIVATE)
        var list = allVideos.filter {
            (folderFilter == null || it.folder == folderFilter) &&
                (query.isEmpty() || it.title.lowercase().contains(query) ||
                    it.folder.lowercase().contains(query))
        }
        list = when (sortMode) {
            SORT_NAME -> list.sortedBy { it.title.lowercase() }
            SORT_SIZE -> list.sortedByDescending { it.sizeBytes }
            SORT_DURATION -> list.sortedByDescending { it.durationMs }
            else -> list.sortedByDescending { it.dateAddedSec }
        }
        displayed = when (mode) {
            MODE_FOLDERS -> list.groupBy { it.folder }.map { (folder, videos) ->
                VideoItem(
                    uri = videos.first().uri,
                    title = folder,
                    durationMs = 0,
                    sizeBytes = 0,
                    dateAddedSec = videos.maxOf { it.dateAddedSec },
                    folder = folder,
                    width = 0,
                    height = 0,
                    isFolder = true,
                    folderCount = videos.size
                )
            }.sortedBy { it.title.lowercase() }
            MODE_RECENT -> list
                .filter { prefs.getLong("played_${it.uri}", 0L) > 0 }
                .sortedByDescending { prefs.getLong("played_${it.uri}", 0L) }
            else -> list
        }
        adapter.submit(displayed)
        emptyView.visibility = if (displayed.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun playFromList(position: Int) {
        val videos = displayed.filter { !it.isFolder }.take(500)
        if (videos.isEmpty()) return
        val clicked = displayed.getOrNull(position) ?: return
        val index = videos.indexOfFirst { it.uri == clicked.uri }.coerceAtLeast(0)
        val intent = Intent(this, PlayerActivity::class.java).apply {
            putStringArrayListExtra(
                PlayerActivity.EXTRA_URIS,
                ArrayList(videos.map { it.uri.toString() })
            )
            putStringArrayListExtra(
                PlayerActivity.EXTRA_TITLES,
                ArrayList(videos.map { it.title })
            )
            putExtra(PlayerActivity.EXTRA_INDEX, index)
        }
        startActivity(intent)
    }

    private fun playSingle(uri: Uri, title: String) {
        val intent = Intent(this, PlayerActivity::class.java).apply {
            putStringArrayListExtra(
                PlayerActivity.EXTRA_URIS, arrayListOf(uri.toString())
            )
            putStringArrayListExtra(PlayerActivity.EXTRA_TITLES, arrayListOf(title))
            putExtra(PlayerActivity.EXTRA_INDEX, 0)
        }
        startActivity(intent)
    }

    private fun displayName(uri: Uri): String {
        var name = uri.lastPathSegment ?: "Video"
        try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (col >= 0 && cursor.moveToFirst()) {
                    cursor.getString(col)?.let { name = it }
                }
            }
        } catch (_: Exception) {
        }
        return name
    }

    private fun showOpenUrlDialog() {
        val input = EditText(this).apply {
            hint = "https://example.com/video.mp4 or stream.m3u8"
            setPadding(48, 32, 48, 16)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.open_url)
            .setView(input)
            .setPositiveButton("Play") { _, _ ->
                val url = input.text.toString().trim()
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    playSingle(Uri.parse(url), url.substringAfterLast('/').ifEmpty { "Stream" })
                } else {
                    Toast.makeText(this, "Enter a valid http/https URL", Toast.LENGTH_SHORT)
                        .show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSortDialog() {
        val options = arrayOf("Date (newest first)", "Name (A-Z)", "Size (largest first)", "Duration (longest first)")
        AlertDialog.Builder(this)
            .setTitle(R.string.sort)
            .setSingleChoiceItems(options, sortMode) { dialog, which ->
                sortMode = which
                applyFilter()
                dialog.dismiss()
            }
            .show()
    }

    companion object {
        private const val MODE_ALL = 0
        private const val MODE_FOLDERS = 1
        private const val MODE_RECENT = 2
        private const val SORT_DATE = 0
        private const val SORT_NAME = 1
        private const val SORT_SIZE = 2
        private const val SORT_DURATION = 3
    }
}
