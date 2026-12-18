package com.example.aivlc

import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object SubtitleFinder {

    private const val BASE = "https://api.opensubtitles.com/api/v1"

    data class Result(val fileId: Long, val title: String, val language: String, val downloads: Int)

    private fun open(path: String, apiKey: String, method: String, token: String? = null): HttpURLConnection {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 10000
        c.readTimeout = 20000
        c.setRequestProperty("Api-Key", apiKey)
        c.setRequestProperty("User-Agent", "AIVLC v1.0")
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Accept", "application/json")
        if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        return c
    }

    private fun readBody(c: HttpURLConnection): String {
        val stream = if (c.responseCode >= 400) c.errorStream else c.inputStream
        val text = stream?.bufferedReader()?.readText() ?: ""
        if (c.responseCode >= 400) {
            val msg = try { JSONObject(text).optString("message") } catch (_: Exception) { "" }
            throw Exception(msg.ifBlank { "HTTP ${c.responseCode}" })
        }
        return text
    }

    fun search(apiKey: String, query: String, language: String): List<Result> {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val c = open("/subtitles?query=$q&languages=$language&order_by=download_count", apiKey, "GET")
        val data = JSONObject(readBody(c)).optJSONArray("data") ?: return emptyList()
        val out = ArrayList<Result>()
        for (i in 0 until data.length()) {
            val a = data.getJSONObject(i).optJSONObject("attributes") ?: continue
            val files = a.optJSONArray("files") ?: continue
            if (files.length() == 0) continue
            out.add(
                Result(
                    files.getJSONObject(0).getLong("file_id"),
                    a.optString("release").ifBlank { a.optString("feature_details") },
                    a.optString("language"),
                    a.optInt("download_count")
                )
            )
            if (out.size >= 15) break
        }
        return out
    }

    private fun login(apiKey: String, user: String, pass: String): String {
        val c = open("/login", apiKey, "POST")
        c.doOutput = true
        c.outputStream.use { it.write(JSONObject().put("username", user).put("password", pass).toString().toByteArray()) }
        return JSONObject(readBody(c)).getString("token")
    }

    fun download(apiKey: String, user: String, pass: String, fileId: Long, dir: File): File {
        val token = login(apiKey, user, pass)
        val c = open("/download", apiKey, "POST", token)
        c.doOutput = true
        c.outputStream.use { it.write(JSONObject().put("file_id", fileId).toString().toByteArray()) }
        val link = JSONObject(readBody(c)).getString("link")
        val f = URL(link).openConnection() as HttpURLConnection
        f.connectTimeout = 10000
        f.readTimeout = 20000
        dir.mkdirs()
        val out = File(dir, "online_$fileId.srt")
        f.inputStream.use { i -> out.outputStream().use { i.copyTo(it) } }
        if (out.length() == 0L) throw Exception("Empty subtitle file")
        return out
    }
}
