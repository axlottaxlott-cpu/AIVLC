package com.example.aivlc

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class ChannelTileAdapter(
    private val context: Context,
    private var items: List<Channel>,
    private val onClick: (Channel) -> Unit,
    private val onLongClick: (Channel) -> Unit = {}
) : BaseAdapter() {

    private val inflater = LayoutInflater.from(context)
    private val pool = Executors.newFixedThreadPool(4)
    private val cache = object : LruCache<String, Bitmap>(80) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())

    fun submit(list: List<Channel>) { items = list; notifyDataSetChanged() }

    override fun getCount(): Int = items.size
    override fun getItem(position: Int): Channel = items[position]
    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val view = convertView ?: inflater.inflate(R.layout.item_channel_tile, parent, false)
        val channel = items[position]
        val holder = Holder(
            view.findViewById(R.id.tileLogo),
            view.findViewById(R.id.tileFallback),
            view.findViewById(R.id.tileName),
            view.findViewById(R.id.tileGroup)
        )
        holder.name.text = channel.name
        holder.group.text = if (channel.group.isNotBlank()) channel.group else "Live TV"
        holder.logo.setImageDrawable(null)
        val first = channel.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        holder.fallback.text = first
        holder.fallback.visibility = View.VISIBLE

        val url = channel.logo
        if (!url.isNullOrBlank()) {
            val cached = cache.get(url)
            if (cached != null) {
                holder.logo.setImageBitmap(cached)
                holder.fallback.visibility = View.GONE
            } else {
                pool.execute {
                    val bmp = fetch(url)
                    if (bmp != null) {
                        cache.put(url, bmp)
                        ui.post {
                            if (holder.logo.tag == url) {
                                holder.logo.setImageBitmap(bmp)
                                holder.fallback.visibility = View.GONE
                            }
                        }
                    }
                }
            }
            holder.logo.tag = url
        } else holder.logo.tag = null

        view.setOnClickListener { onClick(channel) }
        view.setOnLongClickListener { onLongClick(channel); true }
        return view
    }

    private fun fetch(link: String): Bitmap? = try {
        val conn = URL(link).openConnection() as HttpURLConnection
        conn.connectTimeout = 6000
        conn.readTimeout = 6000
        conn.setRequestProperty("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
        val bytes = conn.inputStream.use { it.readBytes() }
        conn.disconnect()
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (e: Exception) { null }

    private data class Holder(
        val logo: ImageView,
        val fallback: TextView,
        val name: TextView,
        val group: TextView
    )
}
