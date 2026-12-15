package com.techhelperz.thplayer

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar

data class Song(
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val albumId: Long
)

class MusicActivity : AppCompatActivity() {

    private lateinit var player: ExoPlayer
    private lateinit var adapter: SongAdapter
    private lateinit var emptyView: TextView
    private lateinit var nowPlaying: TextView
    private lateinit var playPauseButton: Button
    private lateinit var seekBar: SeekBar
    private lateinit var positionText: TextView
    private lateinit var durationText: TextView
    private var allSongs: List<Song> = emptyList()
    private var displayed: List<Song> = emptyList()
    private var query = ""
    private var seeking = false
    private val handler = Handler(Looper.getMainLooper())

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { loadSongs() }

    private val progressRunnable = object : Runnable {
        override fun run() {
            if (::player.isInitialized && !seeking) {
                val duration = player.duration
                if (duration > 0) {
                    seekBar.max = (duration / 1000).toInt()
                    seekBar.progress = (player.currentPosition / 1000).toInt()
                    durationText.text = Format.duration(duration)
                }
                positionText.text = Format.duration(player.currentPosition)
            }
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppSettings.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_music)

        findViewById<MaterialToolbar>(R.id.toolbar)
            .setNavigationOnClickListener { finish() }
        emptyView = findViewById(R.id.empty)
        nowPlaying = findViewById(R.id.nowPlaying)
        playPauseButton = findViewById(R.id.playPauseButton)
        seekBar = findViewById(R.id.seekBar)
        positionText = findViewById(R.id.positionText)
        durationText = findViewById(R.id.durationText)

        player = ExoPlayer.Builder(this).build()
        player.setWakeMode(C.WAKE_MODE_LOCAL)
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playPauseButton.text = if (isPlaying) "⏸" else "▶"
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val title = mediaItem?.mediaMetadata?.title?.toString()
                val artist = mediaItem?.mediaMetadata?.artist?.toString()
                nowPlaying.text = when {
                    title == null -> "Select a song"
                    artist.isNullOrBlank() || artist == "<unknown>" -> title
                    else -> "$title — $artist"
                }
            }
        })

        val list = findViewById<RecyclerView>(R.id.list)
        list.layoutManager = LinearLayoutManager(this)
        adapter = SongAdapter { _, position -> playFrom(position) }
        list.adapter = adapter

        findViewById<EditText>(R.id.search).addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim()?.lowercase() ?: ""
                applyFilter()
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        playPauseButton.setOnClickListener {
            if (player.mediaItemCount == 0) {
                if (displayed.isNotEmpty()) playFrom(0)
            } else if (player.isPlaying) player.pause() else player.play()
        }
        findViewById<Button>(R.id.nextButton).setOnClickListener {
            if (player.hasNextMediaItem()) player.seekToNextMediaItem()
        }
        findViewById<Button>(R.id.prevButton).setOnClickListener {
            if (player.currentPosition > 3000) player.seekTo(0)
            else if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
        }
        val shuffleButton = findViewById<Button>(R.id.shuffleButton)
        shuffleButton.setOnClickListener {
            player.shuffleModeEnabled = !player.shuffleModeEnabled
            shuffleButton.alpha = if (player.shuffleModeEnabled) 1f else 0.5f
            Toast.makeText(
                this,
                "Shuffle ${if (player.shuffleModeEnabled) "on" else "off"}",
                Toast.LENGTH_SHORT
            ).show()
        }
        shuffleButton.alpha = 0.5f
        val repeatButton = findViewById<Button>(R.id.repeatButton)
        repeatButton.setOnClickListener {
            player.repeatMode = when (player.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            repeatButton.text = if (player.repeatMode == Player.REPEAT_MODE_ONE) "🔂" else "🔁"
            repeatButton.alpha = if (player.repeatMode == Player.REPEAT_MODE_OFF) 0.5f else 1f
        }
        repeatButton.alpha = 0.5f

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) positionText.text = Format.duration(progress * 1000L)
            }
            override fun onStartTrackingTouch(bar: SeekBar?) { seeking = true }
            override fun onStopTrackingTouch(bar: SeekBar?) {
                seeking = false
                player.seekTo((bar?.progress ?: 0) * 1000L)
            }
        })

        ensurePermissionAndLoad()
        handler.post(progressRunnable)
    }

    private fun ensurePermissionAndLoad() {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(this, permission) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            loadSongs()
        } else {
            permissionLauncher.launch(permission)
        }
    }

    private fun loadSongs() {
        Thread {
            val songs = querySongs()
            runOnUiThread {
                allSongs = songs
                applyFilter()
            }
        }.start()
    }

    private fun querySongs(): List<Song> {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID
        )
        val result = mutableListOf<Song>()
        try {
            contentResolver.query(
                collection, projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
                MediaStore.Audio.Media.TITLE + " ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    result.add(
                        Song(
                            uri = ContentUris.withAppendedId(collection, id),
                            title = cursor.getString(titleCol) ?: "Song",
                            artist = if (artistCol >= 0) {
                                cursor.getString(artistCol) ?: ""
                            } else "",
                            album = if (albumCol >= 0) {
                                cursor.getString(albumCol) ?: ""
                            } else "",
                            durationMs = if (durCol >= 0) cursor.getLong(durCol) else 0,
                            albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else 0
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun applyFilter() {
        displayed = allSongs.filter {
            query.isEmpty() || it.title.lowercase().contains(query) ||
                it.artist.lowercase().contains(query) ||
                it.album.lowercase().contains(query)
        }
        adapter.submit(displayed)
        emptyView.visibility = if (displayed.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun playFrom(position: Int) {
        val songs = displayed.take(1000)
        if (songs.isEmpty()) return
        val items = songs.map { song ->
            MediaItem.Builder()
                .setUri(song.uri)
                .setMediaMetadata(
                    androidx.media3.common.MediaMetadata.Builder()
                        .setTitle(song.title)
                        .setArtist(song.artist)
                        .setAlbumTitle(song.album)
                        .build()
                )
                .build()
        }
        player.setMediaItems(items, position.coerceIn(0, songs.lastIndex), 0L)
        player.prepare()
        player.play()
    }

    override fun onDestroy() {
        handler.removeCallbacks(progressRunnable)
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }

    class SongAdapter(
        private val onClick: (Song, Int) -> Unit
    ) : RecyclerView.Adapter<SongAdapter.Holder>() {

        private var items: List<Song> = emptyList()

        fun submit(newItems: List<Song>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_song, parent, false)
            return Holder(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val song = items[position]
            holder.title.text = song.title
            val artist = if (song.artist.isBlank() || song.artist == "<unknown>") {
                "Unknown artist"
            } else song.artist
            holder.meta.text = if (song.album.isBlank()) artist else "$artist • ${song.album}"
            holder.duration.text = Format.duration(song.durationMs)
            holder.art.setImageResource(android.R.drawable.ic_media_play)
            if (song.albumId > 0) {
                try {
                    val artUri = ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        song.albumId
                    )
                    holder.art.setImageURI(artUri)
                    if (holder.art.drawable == null) {
                        holder.art.setImageResource(android.R.drawable.ic_media_play)
                    }
                } catch (_: Exception) {
                    holder.art.setImageResource(android.R.drawable.ic_media_play)
                }
            }
            holder.itemView.setOnClickListener {
                onClick(song, holder.bindingAdapterPosition)
            }
        }

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val art: ImageView = view.findViewById(R.id.art)
            val title: TextView = view.findViewById(R.id.title)
            val meta: TextView = view.findViewById(R.id.meta)
            val duration: TextView = view.findViewById(R.id.duration)
        }
    }
}
