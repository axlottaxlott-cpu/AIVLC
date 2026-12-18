package com.example.aivlc

import android.content.Context
import org.xmlpull.v1.XmlPullParser
import android.util.Xml
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.GZIPInputStream

data class Programme(
    val channelId: String,
    val channelName: String,
    val title: String,
    val description: String,
    val start: Long,
    val end: Long
) {
    fun timeRange(): String {
        val f = SimpleDateFormat("HH:mm", Locale.getDefault())
        return f.format(Date(start)) + "-" + f.format(Date(end))
    }
}

object Epg {
    fun catchupUrl(template: String, startMs: Long, endMs: Long): String {
        val s = (startMs / 1000).toString()
        val e = (endMs / 1000).toString()
        return template
            .replace("{utc}", s).replace("{lutc}", e)
            .replace("{start}", s).replace("{end}", e)
            .replace("\${start}", s).replace("\${end}", e)
    }

    private const val INDIA = "https://epgshare01.online/epgshare01/epg_ripper_IN1.xml.gz"
    private const val TTL_MS = 3 * 60 * 60 * 1000L
    private var cache: List<Programme> = emptyList()
    private var cacheTs = 0L

    fun indiaGuide(context: Context, force: Boolean = false): List<Programme> {
        if (!force && cache.isNotEmpty() && System.currentTimeMillis() - cacheTs < TTL_MS) return cache
        val text = download(INDIA)
        val parsed = parse(text)
        cache = parsed
        cacheTs = System.currentTimeMillis()
        return parsed
    }

    private fun download(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.setRequestProperty("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
        val stream = if (url.endsWith(".gz")) GZIPInputStream(BufferedInputStream(conn.inputStream))
                     else BufferedInputStream(conn.inputStream)
        val text = stream.bufferedReader().use { it.readText() }
        conn.disconnect()
        return text
    }

    private fun parseTime(value: String): Long {
        val cleaned = value.trim().substringBefore(" ")
        val formats = listOf("yyyyMMddHHmmss", "yyyyMMddHHmm")
        for (f in formats) {
            try {
                return SimpleDateFormat(f, Locale.US).parse(cleaned)?.time ?: 0L
            } catch (_: Exception) { }
        }
        return 0L
    }

    private fun parse(text: String): List<Programme> {
        val names = HashMap<String, String>()
        val result = ArrayList<Programme>()
        val parser = Xml.newPullParser()
        parser.setInput(text.reader())
        var channelId = ""
        var title = ""
        var desc = ""
        var start = 0L
        var stop = 0L
        var tag = ""
        var inProgramme = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    tag = parser.name
                    if (tag == "channel") {
                        channelId = parser.getAttributeValue(null, "id") ?: ""
                    } else if (tag == "programme") {
                        inProgramme = true
                        channelId = parser.getAttributeValue(null, "channel") ?: ""
                        start = parseTime(parser.getAttributeValue(null, "start") ?: "")
                        stop = parseTime(parser.getAttributeValue(null, "stop") ?: "")
                        title = ""; desc = ""
                    }
                }
                XmlPullParser.TEXT -> {
                    val value = parser.text
                    if (!value.isNullOrBlank()) when (tag) {
                        "display-name" -> if (!inProgramme) names[channelId] = value.trim()
                        "title" -> if (inProgramme) title += value
                        "desc" -> if (inProgramme) desc += value
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "programme") {
                        if (title.isNotBlank() && stop > start) {
                            result.add(Programme(channelId, names[channelId] ?: channelId,
                                title.trim(), desc.trim(), start, stop))
                        }
                        inProgramme = false
                    }
                    tag = ""
                }
            }
            event = parser.next()
        }
        return result
    }
}

