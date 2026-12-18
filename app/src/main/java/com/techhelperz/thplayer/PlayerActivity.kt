package com.techhelperz.thplayer

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Rational
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlin.math.abs

class PlayerActivity : AppCompatActivity() {

    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var titleText: TextView
    private lateinit var indicator: TextView
    private lateinit var topBar: View
    private lateinit var actionBar: View
    private lateinit var unlockButton: Button
    private lateinit var speedButton: Button
    private lateinit var aspectButton: Button

    private var uris: List<String> = emptyList()
    private var titles: List<String> = emptyList()
    private var locked = false
    private var uiVisible = true
    private var aspectIndex = 0
    private var backgroundPlay = false
    private var isLive = false
    private var sleepHandler = Handler(Looper.getMainLooper())
    private var sleepRunnable: Runnable? = null
    private val indicatorHandler = Handler(Looper.getMainLooper())

    private val subtitleLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) addExternalSubtitle(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        playerView = findViewById(R.id.playerView)
        titleText = findViewById(R.id.titleText)
        indicator = findViewById(R.id.indicator)
        topBar = findViewById(R.id.topBar)
        actionBar = findViewById(R.id.actionBar)
        unlockButton = findViewById(R.id.unlockButton)
        speedButton = findViewById(R.id.speedButton)
        aspectButton = findViewById(R.id.aspectButton)

        backgroundPlay = getSharedPreferences("settings", MODE_PRIVATE)
            .getBoolean("background_play", false)

        uris = intent.getStringArrayListExtra(EXTRA_URIS) ?: emptyList()
        titles = intent.getStringArrayListExtra(EXTRA_TITLES) ?: emptyList()
        if (uris.isEmpty()) {
            val data = intent.data
            if (data != null) {
                uris = listOf(data.toString())
                titles = listOf(data.lastPathSegment ?: "Video")
            }
        }
        if (uris.isEmpty()) {
            Toast.makeText(this, "No video to play", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val startIndex = intent.getIntExtra(EXTRA_INDEX, 0)
            .coerceIn(0, uris.lastIndex)

        player = ExoPlayer.Builder(this).build()
        playerView.player = player
        isLive = intent.getBooleanExtra(EXTRA_LIVE, false)
        player.setWakeMode(if (isLive) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL)
        player.repeatMode = Player.REPEAT_MODE_OFF

        val mediaItems = uris.mapIndexed { index, uri ->
            MediaItem.Builder()
                .setUri(Uri.parse(uri))
                .setMediaId(uri)
                .setMediaMetadata(
                    androidx.media3.common.MediaMetadata.Builder()
                        .setTitle(titles.getOrNull(index) ?: "Video")
                        .build()
                )
                .build()
        }
        player.setMediaItems(mediaItems, startIndex, 0L)
        player.prepare()

        val savedPos = if (isLive) 0L else savedPosition(uris[startIndex])
        if (savedPos > 5000) {
            player.seekTo(startIndex, savedPos)
            showIndicator("Resumed at ${Format.duration(savedPos)}")
        }
        player.playWhenReady = true
        updateTitle()

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                updateTitle()
            }

            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(
                    this@PlayerActivity,
                    "Playback error: ${error.errorCodeName}",
                    Toast.LENGTH_LONG
                ).show()
            }
        })

        setupButtons()
        setupGestures()
        enterImmersive()
    }

    private fun setupButtons() {
        findViewById<Button>(R.id.backButton).setOnClickListener { finish() }
        findViewById<Button>(R.id.lockButton).setOnClickListener { setLocked(true) }
        unlockButton.setOnClickListener { setLocked(false) }
        speedButton.setOnClickListener { showSpeedDialog() }
        aspectButton.setOnClickListener { cycleAspect() }
        findViewById<Button>(R.id.audioButton).setOnClickListener {
            showTrackDialog(C.TRACK_TYPE_AUDIO, "Audio track")
        }
        findViewById<Button>(R.id.subtitleButton).setOnClickListener {
            showSubtitleDialog()
        }
        findViewById<Button>(R.id.pipButton).setOnClickListener { enterPip() }
        findViewById<Button>(R.id.moreButton).setOnClickListener { showMoreDialog() }
    }

    private fun setLocked(value: Boolean) {
        locked = value
        topBar.visibility = if (value) View.GONE else View.VISIBLE
        actionBar.visibility = if (value) View.GONE else View.VISIBLE
        unlockButton.visibility = if (value) View.VISIBLE else View.GONE
        if (value) playerView.hideController() else playerView.showController()
        showIndicator(if (value) "Controls locked" else "Controls unlocked")
    }

    private fun cycleAspect() {
        aspectIndex = (aspectIndex + 1) % 3
        val (mode, label) = when (aspectIndex) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL to "Fill"
            2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom"
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT to "Fit"
        }
        playerView.resizeMode = mode
        aspectButton.text = label
        showIndicator(label)
    }

    private fun showSpeedDialog() {
        val speeds = floatArrayOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)
        val labels = speeds.map { "${it}x" }.toTypedArray()
        val current = speeds.indexOfFirst { abs(it - player.playbackParameters.speed) < 0.01f }
        AlertDialog.Builder(this)
            .setTitle("Playback speed")
            .setSingleChoiceItems(labels, current) { dialog, which ->
                player.setPlaybackSpeed(speeds[which])
                speedButton.text = labels[which]
                dialog.dismiss()
            }
            .show()
    }

    private fun showSubtitleDialog() {
        val options = arrayOf(
            "Subtitle track", "Add external subtitle (.srt / .vtt)", "Turn subtitles off"
        )
        AlertDialog.Builder(this)
            .setTitle("Subtitles")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showTrackDialog(C.TRACK_TYPE_TEXT, "Subtitle track")
                    1 -> subtitleLauncher.launch(arrayOf("*/*"))
                    2 -> {
                        player.trackSelectionParameters =
                            player.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                        Toast.makeText(this, "Subtitles off", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    private fun showTrackDialog(trackType: Int, title: String) {
        val groups = player.currentTracks.groups.filter { it.type == trackType }
        if (groups.isEmpty()) {
            Toast.makeText(this, "No $title available in this video", Toast.LENGTH_SHORT)
                .show()
            return
        }
        val labels = mutableListOf<String>()
        val choices = mutableListOf<Pair<Int, Int>>()
        groups.forEachIndexed { groupIndex, group ->
            for (trackIndex in 0 until group.length) {
                val format = group.getTrackFormat(trackIndex)
                val name = format.label ?: format.language ?: "Track ${labels.size + 1}"
                val extra = buildString {
                    if (!format.language.isNullOrBlank() && format.label != null) {
                        append(" (${format.language})")
                    }
                    if (format.codecs != null) append(" • ${format.codecs}")
                }
                labels.add(name + extra)
                choices.add(groupIndex to trackIndex)
            }
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(labels.toTypedArray()) { _, which ->
                val (groupIndex, trackIndex) = choices[which]
                val group = groups[groupIndex]
                player.trackSelectionParameters =
                    player.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(trackType, false)
                        .setOverrideForType(
                            TrackSelectionOverride(group.mediaTrackGroup, trackIndex)
                        )
                        .build()
            }
            .show()
    }

    private fun addExternalSubtitle(uri: Uri) {
        val name = displayName(uri).lowercase()
        val mime = when {
            name.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            name.endsWith(".ass") || name.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        val index = player.currentMediaItemIndex
        val position = player.currentPosition
        val wasPlaying = player.isPlaying
        val subtitle = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(mime)
            .setLanguage("en")
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        val current = player.currentMediaItem ?: return
        val updated = current.buildUpon()
            .setSubtitleConfigurations(listOf(subtitle))
            .build()
        player.replaceMediaItem(index, updated)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        player.seekTo(index, position)
        player.playWhenReady = wasPlaying
        Toast.makeText(this, "Subtitle added", Toast.LENGTH_SHORT).show()
    }

    private fun displayName(uri: Uri): String {
        var name = uri.lastPathSegment ?: "subtitle.srt"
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

    private fun showMoreDialog() {
        val repeatLabel = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> "Repeat: One"
            Player.REPEAT_MODE_ALL -> "Repeat: All"
            else -> "Repeat: Off"
        }
        val options = arrayOf(
            repeatLabel,
            "Shuffle: ${if (player.shuffleModeEnabled) "On" else "Off"}",
            "Sleep timer",
            "Background play: ${if (backgroundPlay) "On" else "Off"}",
            "Rotate screen",
            "About TH Player"
        )
        AlertDialog.Builder(this)
            .setTitle("More")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        player.repeatMode = when (player.repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                            else -> Player.REPEAT_MODE_OFF
                        }
                        showIndicator(
                            when (player.repeatMode) {
                                Player.REPEAT_MODE_ONE -> "Repeat one"
                                Player.REPEAT_MODE_ALL -> "Repeat all"
                                else -> "Repeat off"
                            }
                        )
                    }
                    1 -> {
                        player.shuffleModeEnabled = !player.shuffleModeEnabled
                        showIndicator("Shuffle ${if (player.shuffleModeEnabled) "on" else "off"}")
                    }
                    2 -> showSleepTimerDialog()
                    3 -> {
                        backgroundPlay = !backgroundPlay
                        getSharedPreferences("settings", MODE_PRIVATE).edit()
                            .putBoolean("background_play", backgroundPlay).apply()
                        showIndicator("Background play ${if (backgroundPlay) "on" else "off"}")
                    }
                    4 -> {
                        requestedOrientation =
                            if (resources.configuration.orientation ==
                                Configuration.ORIENTATION_LANDSCAPE
                            ) {
                                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                            }
                    }
                    5 -> startActivity(Intent(this, AboutActivity::class.java))
                }
            }
            .show()
    }

    private fun showSleepTimerDialog() {
        val labels = arrayOf("Off", "15 minutes", "30 minutes", "45 minutes", "60 minutes")
        val minutes = intArrayOf(0, 15, 30, 45, 60)
        AlertDialog.Builder(this)
            .setTitle("Sleep timer")
            .setItems(labels) { _, which ->
                sleepRunnable?.let { sleepHandler.removeCallbacks(it) }
                if (minutes[which] > 0) {
                    val runnable = Runnable {
                        player.pause()
                        Toast.makeText(this, "Sleep timer: playback paused", Toast.LENGTH_LONG)
                            .show()
                    }
                    sleepRunnable = runnable
                    sleepHandler.postDelayed(runnable, minutes[which] * 60_000L)
                    showIndicator("Sleep in ${minutes[which]} min")
                } else {
                    showIndicator("Sleep timer off")
                }
            }
            .show()
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            } catch (_: Exception) {
                Toast.makeText(this, "Picture-in-picture not available", Toast.LENGTH_SHORT)
                    .show()
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (::player.isInitialized && player.isPlaying && !backgroundPlay) {
            enterPip()
        }
    }

    private fun setupGestures() {
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        var gestureMode = 0 // 1 = brightness, 2 = volume, 3 = seek
        var startBrightness = 0.5f
        var startVolume = 0
        var seekStartPosition = 0L
        var seekDeltaMs = 0L

        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                gestureMode = 0
                seekDeltaMs = 0
                val currentBrightness = window.attributes.screenBrightness
                startBrightness = if (currentBrightness < 0) 0.5f else currentBrightness
                startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                seekStartPosition = player.currentPosition
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (locked) return true
                val width = playerView.width.toFloat()
                if (e.x in width * 0.35f..width * 0.65f) {
                    if (player.isPlaying) player.pause() else player.play()
                    showIndicator(if (player.isPlaying) "▶" else "❚❚")
                } else {
                    toggleUi()
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (locked) return true
                val width = playerView.width.toFloat()
                when {
                    e.x < width * 0.4f -> {
                        player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0))
                        showIndicator("−10s")
                    }
                    e.x > width * 0.6f -> {
                        val duration = player.duration
                        val target = player.currentPosition + 10_000
                        player.seekTo(if (duration > 0) target.coerceAtMost(duration) else target)
                        showIndicator("+10s")
                    }
                    else -> if (player.isPlaying) player.pause() else player.play()
                }
                return true
            }

            override fun onScroll(
                e1: MotionEvent?, e2: MotionEvent,
                distanceX: Float, distanceY: Float
            ): Boolean {
                if (locked || e1 == null) return true
                val dx = e2.x - e1.x
                val dy = e2.y - e1.y
                if (gestureMode == 0 && (abs(dx) > 24 || abs(dy) > 24)) {
                    gestureMode = when {
                        abs(dx) > abs(dy) -> 3
                        e1.x < playerView.width / 2 -> 1
                        else -> 2
                    }
                }
                when (gestureMode) {
                    1 -> {
                        val change = -dy / playerView.height.coerceAtLeast(1)
                        val brightness = (startBrightness + change).coerceIn(0.01f, 1f)
                        val attrs = window.attributes
                        attrs.screenBrightness = brightness
                        window.attributes = attrs
                        showIndicator("Brightness ${(brightness * 100).toInt()}%")
                    }
                    2 -> {
                        val maxVolume = audioManager.getStreamMaxVolume(
                            AudioManager.STREAM_MUSIC
                        ).coerceAtLeast(1)
                        val change = (-dy / playerView.height.coerceAtLeast(1) * maxVolume)
                        val volume = (startVolume + change).toInt().coerceIn(0, maxVolume)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)
                        showIndicator("Volume ${(volume * 100 / maxVolume)}%")
                    }
                    3 -> {
                        seekDeltaMs = (dx / playerView.width.coerceAtLeast(1) * 120_000).toLong()
                        val target = (seekStartPosition + seekDeltaMs).coerceAtLeast(0)
                        val sign = if (seekDeltaMs >= 0) "+" else "−"
                        showIndicator(
                            "$sign${Format.duration(abs(seekDeltaMs))}  •  ${Format.duration(target)}"
                        )
                    }
                }
                return true
            }
        })

        findViewById<View>(R.id.gestureLayer).setOnTouchListener { _, event ->
            detector.onTouchEvent(event)
            if (event.action == MotionEvent.ACTION_UP && gestureMode == 3 && seekDeltaMs != 0L) {
                val duration = player.duration
                var target = (seekStartPosition + seekDeltaMs).coerceAtLeast(0)
                if (duration > 0) target = target.coerceAtMost(duration)
                player.seekTo(target)
            }
            true
        }
    }

    private fun toggleUi() {
        uiVisible = !uiVisible
        topBar.visibility = if (uiVisible) View.VISIBLE else View.GONE
        actionBar.visibility = if (uiVisible) View.VISIBLE else View.GONE
        if (uiVisible) playerView.showController() else playerView.hideController()
    }

    private fun showIndicator(text: String) {
        indicator.text = text
        indicator.visibility = View.VISIBLE
        indicatorHandler.removeCallbacksAndMessages(null)
        indicatorHandler.postDelayed({ indicator.visibility = View.GONE }, 900)
    }

    private fun updateTitle() {
        val index = player.currentMediaItemIndex
        titleText.text = titles.getOrNull(index)
            ?: player.currentMediaItem?.mediaMetadata?.title?.toString()
            ?: "TH Player"
    }

    private fun savedPosition(uri: String): Long {
        return getSharedPreferences("playback", MODE_PRIVATE)
            .getLong("pos_$uri", 0L)
    }

    private fun savePosition() {
        if (!::player.isInitialized || isLive) return
        val uri = uris.getOrNull(player.currentMediaItemIndex) ?: return
        val position = player.currentPosition
        val duration = player.duration
        val editor = getSharedPreferences("playback", MODE_PRIVATE).edit()
        if (duration > 0 && position > duration - 10_000) {
            editor.remove("pos_$uri")
        } else if (position > 0) {
            editor.putLong("pos_$uri", position)
        }
        editor.putLong("played_$uri", System.currentTimeMillis())
        editor.apply()
    }

    private fun enterImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        topBar.visibility = if (isInPictureInPictureMode) View.GONE else View.VISIBLE
        actionBar.visibility = if (isInPictureInPictureMode) View.GONE else View.VISIBLE
        playerView.useController = !isInPictureInPictureMode
    }

    override fun onPause() {
        super.onPause()
        savePosition()
        if (::player.isInitialized && !backgroundPlay && !isInPictureInPictureMode) {
            player.pause()
        }
    }

    override fun onDestroy() {
        savePosition()
        sleepRunnable?.let { sleepHandler.removeCallbacks(it) }
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URIS = "extra_uris"
        const val EXTRA_TITLES = "extra_titles"
        const val EXTRA_INDEX = "extra_index"
        const val EXTRA_LIVE = "extra_live"
    }
}
