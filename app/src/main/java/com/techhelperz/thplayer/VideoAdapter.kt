package com.techhelperz.thplayer

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.LruCache
import android.util.Size
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

class VideoAdapter(
    private val context: Context,
    private val onClick: (VideoItem, Int) -> Unit
) : RecyclerView.Adapter<VideoAdapter.Holder>() {

    private var items: List<VideoItem> = emptyList()
    private var viewType: Int = AppSettings.VIEW_LIST

    fun setViewType(type: Int) {
        if (viewType != type) {
            viewType = type
            notifyDataSetChanged()
        }
    }

    override fun getItemViewType(position: Int): Int = viewType
    private val prefs = context.getSharedPreferences("playback", Context.MODE_PRIVATE)
    private val executor = Executors.newFixedThreadPool(3)
    private val cache = LruCache<String, Bitmap>(64)

    fun submit(newItems: List<VideoItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val layout = when (viewType) {
            AppSettings.VIEW_GRID -> R.layout.item_video_grid
            AppSettings.VIEW_SMALL_CARDS -> R.layout.item_video_small
            else -> R.layout.item_video
        }
        val view = LayoutInflater.from(parent.context)
            .inflate(layout, parent, false)
        return Holder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        if (item.isFolder) {
            holder.duration.visibility = View.GONE
            holder.progress.visibility = View.GONE
            holder.meta.text = "${item.folderCount} videos"
            holder.thumb.setImageResource(android.R.drawable.ic_menu_gallery)
        } else {
            holder.duration.visibility = View.VISIBLE
            holder.duration.text = Format.duration(item.durationMs)
            val resolution = if (item.width > 0 && item.height > 0) {
                " • ${item.width}×${item.height}"
            } else ""
            holder.meta.text = "${item.folder} • ${Format.size(item.sizeBytes)}$resolution"
            val key = item.uri.toString()
            val savedPos = prefs.getLong("pos_$key", 0L)
            if (item.durationMs > 0 && savedPos > 5000 && savedPos < item.durationMs - 10000) {
                holder.progress.visibility = View.VISIBLE
                holder.progress.progress = (savedPos * 100 / item.durationMs).toInt()
            } else {
                holder.progress.visibility = View.GONE
            }
            loadThumbnail(holder.thumb, item)
        }
        holder.itemView.setOnClickListener { onClick(item, holder.bindingAdapterPosition) }
    }

    private fun loadThumbnail(imageView: ImageView, item: VideoItem) {
        val key = item.uri.toString()
        imageView.tag = key
        cache.get(key)?.let {
            imageView.setImageBitmap(it)
            return
        }
        imageView.setImageResource(android.R.drawable.ic_media_play)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        executor.execute {
            try {
                val bitmap = context.contentResolver.loadThumbnail(
                    item.uri, Size(320, 180), null
                )
                cache.put(key, bitmap)
                imageView.post {
                    if (imageView.tag == key) imageView.setImageBitmap(bitmap)
                }
            } catch (_: Exception) {
                // Keep placeholder for files without a thumbnail.
            }
        }
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val thumb: ImageView = view.findViewById(R.id.thumb)
        val duration: TextView = view.findViewById(R.id.duration)
        val title: TextView = view.findViewById(R.id.title)
        val meta: TextView = view.findViewById(R.id.meta)
        val progress: ProgressBar = view.findViewById(R.id.progress)
    }
}
