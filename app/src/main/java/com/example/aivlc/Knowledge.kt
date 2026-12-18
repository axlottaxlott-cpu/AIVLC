package com.example.aivlc

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** General knowledge from Wikipedia (free, not Google). */
object Knowledge {
    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 10000
        c.setRequestProperty("User-Agent", "AIVLC/1.0")
        return c.inputStream.bufferedReader().readText()
    }

    fun lookup(query: String): String {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val hits = JSONArray(get("https://en.wikipedia.org/w/api.php?action=opensearch&limit=1&format=json&search=$q"))
            .getJSONArray(1)
        if (hits.length() == 0) return "I could not find anything about \"$query\"."
        val title = hits.getString(0)
        val t = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
        val extract = JSONObject(get("https://en.wikipedia.org/api/rest_v1/page/summary/$t")).optString("extract")
        if (extract.isBlank()) return "I could not find a summary for \"$title\"."
        val sentences = extract.split(Regex("(?<=[.!?])\\s+")).take(3).joinToString(" ")
        return "$title: $sentences"
    }
}
