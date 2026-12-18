package com.techhelperz.thplayer

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.net.HttpURLConnection
import java.net.URL

/**
 * Live TV + Radio.
 *
 * Only official / publicly free streams are listed here:
 * - Live TV channels come from the Techhelperz helperzplaylist (legal free
 *   channels only), fetched at runtime so the list can be updated without an
 *   APK update. The built-in list below is the offline fallback.
 * - Radio stations are All India Radio (Akashvani / Prasar Bharati WAVES)
 *   Kerala stations, which are free public-broadcaster streams.
 * No paid-channel restreams and no pirated content.
 */
data class LiveChannel(
    val name: String,
    val category: String,
    val url: String,
    val isRadio: Boolean = false
)

class LiveActivity : AppCompatActivity() {

    private lateinit var adapter: ChannelAdapter
    private lateinit var emptyView: TextView
    private lateinit var statusView: TextView
    private lateinit var categoryChips: ChipGroup
    private lateinit var radioBar: View
    private lateinit var nowPlaying: TextView
    private lateinit var playPauseButton: Button

    private var radioPlayer: ExoPlayer? = null
    private var tvChannels: List<LiveChannel> = FALLBACK_TV
    private var radioMode = false
    private var query = ""
    private var selectedCategory = ALL
    private var displayed: List<LiveChannel> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        AppSettings.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_live)

        findViewById<MaterialToolbar>(R.id.toolbar)
            .setNavigationOnClickListener { finish() }
        emptyView = findViewById(R.id.empty)
        statusView = findViewById(R.id.status)
        categoryChips = findViewById(R.id.categoryChips)
        radioBar = findViewById(R.id.radioBar)
        nowPlaying = findViewById(R.id.nowPlaying)
        playPauseButton = findViewById(R.id.playPauseButton)

        val list = findViewById<RecyclerView>(R.id.list)
        list.layoutManager = LinearLayoutManager(this)
        adapter = ChannelAdapter { channel, position ->
            if (channel.isRadio) playRadio(position) else playTv(position)
        }
        list.adapter = adapter

        findViewById<ChipGroup>(R.id.modeChips).setOnCheckedStateChangeListener { _, ids ->
            radioMode = ids.firstOrNull() == R.id.chipRadio
            selectedCategory = ALL
            radioBar.visibility = if (radioMode) View.VISIBLE else View.GONE
            if (!radioMode) radioPlayer?.pause()
            rebuildCategoryChips()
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

        playPauseButton.setOnClickListener {
            val player = radioPlayer
            when {
                player == null || player.mediaItemCount == 0 -> {
                    if (displayed.isNotEmpty()) playRadio(0)
                }
                player.isPlaying -> player.pause()
                else -> player.play()
            }
        }
        findViewById<Button>(R.id.nextButton).setOnClickListener {
            radioPlayer?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() }
        }
        findViewById<Button>(R.id.prevButton).setOnClickListener {
            radioPlayer?.let { if (it.hasPreviousMediaItem()) it.seekToPreviousMediaItem() }
        }

        rebuildCategoryChips()
        applyFilter()
        fetchRemotePlaylist()
    }

    private fun currentSource(): List<LiveChannel> =
        if (radioMode) RADIO_STATIONS else tvChannels

    private fun rebuildCategoryChips() {
        categoryChips.removeAllViews()
        val categories = listOf(ALL) + currentSource().map { it.category }.distinct()
        for (category in categories) {
            val chip = Chip(this).apply {
                id = View.generateViewId()
                text = category
                isCheckable = true
                isChecked = category == selectedCategory
                setOnClickListener {
                    selectedCategory = category
                    applyFilter()
                }
            }
            categoryChips.addView(chip)
        }
    }

    private fun applyFilter() {
        displayed = currentSource().filter { channel ->
            (selectedCategory == ALL || channel.category == selectedCategory) &&
                (query.isEmpty() || channel.name.lowercase().contains(query) ||
                    channel.category.lowercase().contains(query))
        }
        adapter.submit(displayed)
        emptyView.visibility = if (displayed.isEmpty()) View.VISIBLE else View.GONE
        emptyView.text = if (radioMode) {
            "No radio stations found."
        } else {
            "No live channels found.\nCheck your internet connection."
        }
    }

    private fun playTv(position: Int) {
        if (displayed.isEmpty()) return
        val intent = Intent(this, PlayerActivity::class.java).apply {
            putStringArrayListExtra(
                PlayerActivity.EXTRA_URIS,
                ArrayList(displayed.map { it.url })
            )
            putStringArrayListExtra(
                PlayerActivity.EXTRA_TITLES,
                ArrayList(displayed.map { it.name })
            )
            putExtra(PlayerActivity.EXTRA_INDEX, position.coerceIn(0, displayed.lastIndex))
            putExtra(PlayerActivity.EXTRA_LIVE, true)
        }
        startActivity(intent)
    }

    private fun ensureRadioPlayer(): ExoPlayer {
        radioPlayer?.let { return it }
        val player = ExoPlayer.Builder(this).build()
        player.setWakeMode(C.WAKE_MODE_NETWORK)
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playPauseButton.text = if (isPlaying) "⏸" else "▶"
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val title = mediaItem?.mediaMetadata?.title?.toString()
                nowPlaying.text = if (title.isNullOrBlank()) {
                    "Select a station"
                } else {
                    "📻 $title • LIVE"
                }
                adapter.currentUrl = mediaItem?.mediaId
                adapter.notifyDataSetChanged()
            }

            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(
                    this@LiveActivity,
                    "Radio error: ${error.errorCodeName}. Try another station.",
                    Toast.LENGTH_LONG
                ).show()
            }
        })
        radioPlayer = player
        return player
    }

    private fun playRadio(position: Int) {
        if (displayed.isEmpty()) return
        val player = ensureRadioPlayer()
        val items = displayed.map { station ->
            MediaItem.Builder()
                .setUri(station.url)
                .setMediaId(station.url)
                .setMediaMetadata(
                    androidx.media3.common.MediaMetadata.Builder()
                        .setTitle(station.name)
                        .setArtist("Akashvani • All India Radio")
                        .build()
                )
                .build()
        }
        player.setMediaItems(items, position.coerceIn(0, displayed.lastIndex), 0L)
        player.prepare()
        player.play()
    }

    /** Refresh the TV list from helperzplaylist; keep the fallback on failure. */
    private fun fetchRemotePlaylist() {
        Thread {
            val remote = try {
                val connection = URL(PLAYLIST_URL).openConnection() as HttpURLConnection
                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                connection.setRequestProperty("User-Agent", "THPlayer")
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    emptyList()
                } else {
                    val text = connection.inputStream.bufferedReader().use { it.readText() }
                    parseM3u(text)
                }
            } catch (_: Exception) {
                emptyList()
            }
            if (remote.size >= 3) {
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    tvChannels = remote
                    statusView.text = "Live TV list updated online • ${remote.size} channels"
                    if (!radioMode) {
                        rebuildCategoryChips()
                        applyFilter()
                    }
                }
            } else {
                runOnUiThread {
                    if (!isDestroyed) {
                        statusView.text = "Showing built-in channel list (online update failed)"
                    }
                }
            }
        }.start()
    }

    private fun parseM3u(text: String): List<LiveChannel> {
        val result = mutableListOf<LiveChannel>()
        var name: String? = null
        var category = "Live TV"
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            when {
                line.startsWith("#EXTINF") -> {
                    category = Regex("""group-title="([^"]*)"""")
                        .find(line)?.groupValues?.getOrNull(1)
                        ?.ifBlank { "Live TV" } ?: "Live TV"
                    name = line.substringAfterLast(',').trim().ifBlank { null }
                }
                line.startsWith("http://") || line.startsWith("https://") -> {
                    val channelName = name
                    if (channelName != null && line !in DEAD_URLS) {
                        result.add(LiveChannel(channelName, category, line))
                    }
                    name = null
                }
            }
        }
        return result.distinctBy { it.url }
    }

    override fun onDestroy() {
        radioPlayer?.release()
        radioPlayer = null
        super.onDestroy()
    }

    class ChannelAdapter(
        private val onClick: (LiveChannel, Int) -> Unit
    ) : RecyclerView.Adapter<ChannelAdapter.Holder>() {

        private var items: List<LiveChannel> = emptyList()
        var currentUrl: String? = null

        fun submit(newItems: List<LiveChannel>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_channel, parent, false)
            return Holder(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val channel = items[position]
            holder.badge.text = if (channel.isRadio) "📻" else "📺"
            holder.title.text = channel.name
            holder.meta.text = "${channel.category} • " +
                if (channel.isRadio) "Akashvani (All India Radio)" else "Free live stream"
            holder.liveBadge.text = if (channel.url == currentUrl) "▶ LIVE" else "LIVE"
            holder.itemView.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onClick(channel, pos)
            }
        }

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val badge: TextView = view.findViewById(R.id.badge)
            val title: TextView = view.findViewById(R.id.title)
            val meta: TextView = view.findViewById(R.id.meta)
            val liveBadge: TextView = view.findViewById(R.id.liveBadge)
        }
    }

    companion object {
        private const val ALL = "All"
        private const val PLAYLIST_URL =
            "https://raw.githubusercontent.com/djanshu/helperzplaylist/main/playlist"

        // Verified dead (HTTP 404 on 16 Dec 2026); filtered out of the remote
        // list until helperzplaylist is updated with a working URL.
        private val DEAD_URLS = setOf(
            "https://ntv1.akamaized.net/hls/live/2014075/NASA-NTV1-HLS/master.m3u8"
        )

        // Fallback = helperzplaylist legal free channels, each stream verified
        // responding with an HLS manifest (HTTP 200) on 16 Dec 2026.
        private val FALLBACK_TV = listOf(
            LiveChannel(
                "Asianet News", "Malayalam",
                "https://amg13737-amg13737c1-amgplt0016.playout.now3.amagi.tv/playlist/amg13737-amg13737c1-amgplt0016/playlist.m3u8"
            ),
            LiveChannel(
                "DW English", "News",
                "https://dwamdstream102.akamaized.net/hls/live/2015525/dwstream102/index.m3u8"
            ),
            LiveChannel(
                "TRT World", "News",
                "https://tv-trtworld.medya.trt.com.tr/master.m3u8"
            ),
            LiveChannel(
                "ABC News Live", "News",
                "https://abcnews-streams.akamaized.net/hls/live/2023560/abcnewshudson1/master.m3u8"
            ),
            LiveChannel(
                "CGTN English", "News",
                "https://news.cgtn.com/resource/live/english/cgtn-news.m3u8"
            ),
            LiveChannel(
                "Arirang TV", "News",
                "https://amdlive-ch01-ctnd-com.akamaized.net/arirang_1ch/smil:arirang_1ch.smil/playlist.m3u8"
            ),
            LiveChannel(
                "beIN Sports XTRA", "Sports",
                "https://bein-esp-xumo.amagi.tv/playlist.m3u8"
            ),
            LiveChannel(
                "Red Bull TV", "Sports",
                "https://rbmn-live.akamaized.net/hls/live/590964/BoRB-AT/master.m3u8"
            ),
            LiveChannel(
                "Insight TV", "Entertainment",
                "https://insighttv-samsungau.amagi.tv/playlist.m3u8"
            )
        )

        // All India Radio (Akashvani / Prasar Bharati WAVES) Kerala stations.
        // Each stream verified responding with an HLS manifest (HTTP 200)
        // on 16 Dec 2026.
        private val RADIO_STATIONS = listOf(
            LiveChannel(
                "Akashvani Kerala", "Malayalam",
                "https://radio.wavespb.com/live/6ff13de7ea9b53d7/6ff13de7ea9b53d7.m3u8",
                isRadio = true
            ),
            LiveChannel(
                "FM Rainbow Kochi", "Malayalam",
                "https://radio.wavespb.com/live/7df6f2a8c3c4d33b/7df6f2a8c3c4d33b.m3u8",
                isRadio = true
            ),
            LiveChannel(
                "Akashvani Kochi", "Malayalam",
                "https://radio.wavespb.com/live/70400e7510e87cdf/70400e7510e87cdf.m3u8",
                isRadio = true
            ),
            LiveChannel(
                "VB Malayalam (Vividh Bharati)", "Malayalam",
                "https://radio.wavespb.com/live/ad3a8436a329e2d6/ad3a8436a329e2d6.m3u8",
                isRadio = true
            ),
            LiveChannel(
                "Akashvani Calicut", "Malayalam",
                "https://radio.wavespb.com/live/8321393de70015fc/8321393de70015fc.m3u8",
                isRadio = true
            ),
            LiveChannel(
                "Akashvani Kozhikode Real FM", "Malayalam",
                "https://radio.wavespb.com/live/b69c296065db7627/b69c296065db7627.m3u8",
                isRadio = true
            ),
            LiveChannel(
                "Akashvani Thrissur", "Malayalam",
                "https://radio.wavespb.com/live/f70fdeca437dc326/f70fdeca437dc326.m3u8",
                isRadio = true
            ),
            LiveChannel(
                "Akashvani Kannur", "Malayalam",
                "https://radio.wavespb.com/live/b82c91a395fc4a7d/b82c91a395fc4a7d.m3u8",
                isRadio = true
            ),
            LiveChannel(
                "Akashvani Manjeri", "Malayalam",
                "https://radio.wavespb.com/live/58390a2ed33cea4a/58390a2ed33cea4a.m3u8",
                isRadio = true
            ),
            LiveChannel(
                "Akashvani Devikulam", "Malayalam",
                "https://radio.wavespb.com/live/e97acc829da9bf2a/e97acc829da9bf2a.m3u8",
                isRadio = true
            ),
            LiveChannel(
                "Akashvani Kavaratti", "Malayalam",
                "https://radio.wavespb.com/live/ffb3825f86c4b9e3/ffb3825f86c4b9e3.m3u8",
                isRadio = true
            ),
            LiveChannel(
                "Raagam (AIR Music)", "Music",
                "https://d3r9rhourdc02u.cloudfront.net/assets/radio/airbang04/air036_Auto.m3u8",
                isRadio = true
            )
        )
    }
}
