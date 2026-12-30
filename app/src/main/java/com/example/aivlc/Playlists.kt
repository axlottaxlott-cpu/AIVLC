package com.example.aivlc

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

data class Channel(
    val name: String,
    val url: String,
    val group: String = "",
    val id: String? = null,
    val logo: String? = null,
    val catchupSource: String? = null,
    val catchupDays: Int = 0,
    val referrer: String? = null,
    val userAgent: String? = null
) {
    override fun toString(): String = name
}

object Playlists {
    private const val BASE = "https://iptv-org.github.io/iptv/"
    private const val IPTV_ORG_INDEX_URL = "https://iptv-org.github.io/iptv/index.m3u"
    private const val TTL_MS = 6 * 60 * 60 * 1000L
    private val memory = HashMap<String, List<Channel>>()

    val genres = listOf(
        "News" to "news", "Movies" to "movies", "Entertainment" to "entertainment",
        "Sports" to "sports", "Kids" to "kids", "Animation" to "animation",
        "Music" to "music", "Documentary" to "documentary", "Comedy" to "comedy",
        "Series" to "series", "Family" to "family", "General" to "general",
        "Lifestyle" to "lifestyle", "Cooking" to "cooking", "Travel" to "travel",
        "Science" to "science", "Education" to "education", "Culture" to "culture",
        "Religious" to "religious", "Business" to "business", "Classic" to "classic",
        "Outdoor" to "outdoor", "Public" to "public", "Relax" to "relax",
        "Shop" to "shop", "Weather" to "weather", "Auto" to "auto", "Legislative" to "legislative"
    )

    val countries = listOf(
        "India" to "in", "United States" to "us", "United Kingdom" to "uk",
        "Canada" to "ca", "Australia" to "au", "United Arab Emirates" to "ae",
        "Saudi Arabia" to "sa", "Qatar" to "qa", "Singapore" to "sg",
        "Malaysia" to "my", "Pakistan" to "pk", "Bangladesh" to "bd",
        "Sri Lanka" to "lk", "Nepal" to "np", "Indonesia" to "id",
        "Thailand" to "th", "Philippines" to "ph", "Japan" to "jp",
        "South Korea" to "kr", "China" to "cn", "Germany" to "de",
        "France" to "fr", "Italy" to "it", "Spain" to "es",
        "Netherlands" to "nl", "Russia" to "ru", "Brazil" to "br",
        "Mexico" to "mx", "South Africa" to "za", "Nigeria" to "ng",
        "Kenya" to "ke", "Egypt" to "eg", "Turkey" to "tr",
        "Iran" to "ir", "Israel" to "il", "Poland" to "pl",
        "Sweden" to "se", "Norway" to "no", "Denmark" to "dk",
        "Finland" to "fi", "Ireland" to "ie", "Portugal" to "pt",
        "Greece" to "gr", "Switzerland" to "ch", "Austria" to "at",
        "Belgium" to "be", "New Zealand" to "nz", "Argentina" to "ar",
        "Chile" to "cl", "Colombia" to "co", "Peru" to "pe"
    )

    private fun cacheFile(ctx: Context, path: String) =
        File(ctx.cacheDir, "pl_" + path.replace('/', '_') + ".m3u")

    val extraSources = listOf(
        "x_streamline" to "https://cdn.jsdelivr.net/gh/streamline-iptv/iptv-playlists@dist/countries/in.m3u",
        "x_iptvorg_all" to "https://raw.githubusercontent.com/iptv-org/iptv/master/streams/in.m3u",
        "x_freetv" to "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlists/playlist_india.m3u8"
    )

    val seedLinks = listOf(
        Channel("DD National HD", "https://fta.ektv.in/live/15/master.m3u8", "Backup", null, "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/147.0.0.0 Safari/537.36"),
        Channel("DD National HD", "https://streams.tangotv.in/DDNATIONALHD/ORIGIN/index.m3u8", "Backup", null, null),
        Channel("DD National HD", "https://mumbai-edge.smartplaytv.in/DDNational/index.m3u8", "Backup", null, null),
        Channel("DD News", "https://streams.tangotv.in/DDNEWS/ORIGIN/index.m3u8", "Backup", null, null),
        Channel("DD News", "https://mumbai-edge.smartplaytv.in/DDNews/index.m3u8", "Backup", null, null),
        Channel("DD Kisan", "https://mumbai-edge.smartplaytv.in/DDKisan/index.m3u8", "Backup", null, null),
        Channel("DD Kisan", "https://cdn.pishow.tv/ott/live/223/master.m3u8", "Backup", null, null),
        Channel("DD Kisan", "https://fta.ektv.in/live/148/148_0.m3u8", "Backup", null, "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/147.0.0.0 Safari/537.36"),
        Channel("DD India", "https://mumt05.tangotv.in/87NeALx2DDINDIA/index.m3u8", "Backup", null, null),
        Channel("DD India", "https://mumbai-edge.smartplaytv.in/DDIndia/index.m3u8", "Backup", null, null),
        Channel("DD Sports", "https://mumbai-edge.smartplaytv.in/DDSports/index.m3u8", "Backup", null, null),
        Channel("DD Tamil HD", "https://cdn.pishow.tv/ott/live/1737/master.m3u8", "Backup", null, null),
        Channel("Public TV", "https://cdn.pishow.tv/ott/live/439/master.m3u8", "Backup", null, null),
        Channel("DD Rajasthan", "https://cdn.pishow.tv/ott/live/34/master.m3u8", "Backup", null, null),
        Channel("DD Malayalam", "https://d2lk5u59tns74c.cloudfront.net/out/v1/c313674ffced4c9a90f1bba436df2b9b/index.m3u8", "Backup", null, null),
        Channel("DD Punjabi", "https://d3qs3d2rkhfqrt.cloudfront.net/out/v1/da821c24a59d4e57960497aeaca8fb33/index.m3u8", "Backup", null, null),
        Channel("DD Sahyadri", "https://d3qs3d2rkhfqrt.cloudfront.net/out/v1/66dcc3ebe182447ba42837e746cf0c7c/index.m3u8", "Backup", null, null),
        Channel("DD Bangla", "https://d3qs3d2rkhfqrt.cloudfront.net/out/v1/7ff57cc9046b4c188b51a0d506f36e7f/index.m3u8", "Backup", null, null),
        Channel("DD Odia", "https://mumbai-edge.smartplaytv.in/ddodiya/index.m3u8", "Backup", null, null),
        Channel("NDTV India", "https://ndtvindiaelemarchana.akamaized.net/hls/live/2003679/ndtvindia/master.m3u8", "Backup", null, null),
        Channel("ABP News", "https://d2l4ar6y3mrs4k.cloudfront.net/live-streaming/abpnews-livetv/master.m3u8", "Backup", null, null),
        Channel("TV9 Telugu", "https://dyjmyiv3bp2ez.cloudfront.net/pub-iotv9telcmjhcs/liveabr/playlist.m3u8", "Backup", null, null),
        Channel("TV9 Kannada", "https://dyjmyiv3bp2ez.cloudfront.net/pub-iotv9kanmo6oiq/liveabr/playlist.m3u8", "Backup", null, null),
        Channel("News18 India", "https://nw18live.cdn.jio.com/bpk-tv/News18_India_NW18_MOB/output01/index.m3u8", "Backup", null, null),
    )

    fun loadExtras(ctx: Context): List<Channel> {
        val out = ArrayList<Channel>(seedLinks)
        for ((key, url) in extraSources) {
            try {
                out.addAll(loadFrom(ctx, key, url).filter {
                    it.url.startsWith("http", true) && !it.url.contains("youtube.com", true) && !it.url.contains("youtu.be", true)
                })
            } catch (_: Exception) {}
        }
        return out
    }

    fun load(ctx: Context, path: String): List<Channel> = loadFrom(
        ctx,
        path,
        if (path == "index") IPTV_ORG_INDEX_URL else "$BASE$path.m3u"
    )

    @Synchronized
    fun loadFrom(ctx: Context, path: String, sourceUrl: String): List<Channel> {
        memory[path]?.let { return it }
        val file = cacheFile(ctx, path)
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < TTL_MS
        if (fresh) {
            val parsed = parse(file.readText())
            if (parsed.isNotEmpty()) { memory[path] = parsed; return parsed }
        }
        try {
            val conn = URL(sourceUrl).openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 12000
            val text = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            file.writeText(text)
            val parsed = parse(text)
            memory[path] = parsed
            return parsed
        } catch (e: Exception) {
            if (file.exists()) {
                val parsed = parse(file.readText())
                if (parsed.isNotEmpty()) { memory[path] = parsed; return parsed }
            }
            throw e
        }
    }

    fun parse(text: String): List<Channel> {
        val result = ArrayList<Channel>()
        val seen = HashSet<String>()
        val groupRegex = Regex("group-title=\"([^\"]*)\"")
        val idRegex = Regex("tvg-id=\"([^\"]*)\"")
        var name: String? = null
        var group = ""
        var tvgId = ""
        var logo: String? = null
        var catchupSource: String? = null
        var catchupDays = 0
        var ref: String? = null
        var ua: String? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXTINF") -> {
                    name = line.substringAfterLast(",").trim()
                    group = groupRegex.find(line)?.groupValues?.get(1) ?: ""
                    tvgId = idRegex.find(line)?.groupValues?.get(1) ?: ""
                    logo = Regex("tvg-logo=\"([^\"]*)\"").find(line)?.groupValues?.get(1)
                    catchupSource = Regex("catchup-source=\"([^\"]*)\"").find(line)?.groupValues?.get(1)
                    catchupDays = Regex("catchup-days=\"(\\d+)\"").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    ref = null
                    ua = null
                }
                line.startsWith("#EXTVLCOPT:http-referrer=", true) -> ref = line.substringAfter("=")
                line.startsWith("#EXTVLCOPT:http-user-agent=", true) -> ua = line.substringAfter("=")
                line.isNotEmpty() && !line.startsWith("#") && name != null -> {
                    if (seen.add(line)) result.add(Channel(name, line, group, tvgId, logo, catchupSource, catchupDays, ref, ua))
                    name = null
                }
            }
        }
        return result.sortedBy {
            when {
                it.name.contains("Geo-blocked", true) -> 2
                it.name.contains("Not 24/7", true) -> 1
                else -> 0
            }
        }
    }

    private fun isAlive(c: Channel): Boolean {
        if (!c.url.startsWith("http", true)) return true
        return try {
            val conn = URL(c.url).openConnection() as HttpURLConnection
            conn.connectTimeout = 3500
            conn.readTimeout = 3500
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", c.userAgent ?: "VLC/3.0.20 LibVLC/3.0.20")
            c.referrer?.let { conn.setRequestProperty("Referer", it) }
            val code = conn.responseCode
            if (code >= 400) { conn.disconnect(); false } else {
                val buf = ByteArray(256)
                val n = conn.inputStream.read(buf)
                conn.disconnect()
                n > 0 && (!c.url.contains(".m3u8", true) || String(buf, 0, n).contains("#EXTM3U"))
            }
        } catch (e: Exception) { false }
    }

    fun probe(list: List<Channel>, onProgress: (Int, Int) -> Unit): List<Channel> {
        val pool = Executors.newFixedThreadPool(24)
        val done = AtomicInteger(0)
        val futures = list.map { c ->
            pool.submit<Boolean> {
                val ok = isAlive(c)
                onProgress(done.incrementAndGet(), list.size)
                ok
            }
        }
        val alive = list.filterIndexed { i, _ -> futures[i].get() }
        pool.shutdown()
        return alive
    }

    private fun norm(n: String) = n.replace(Regex("\\(.*?\\)|\\[.*?\\]"), "").trim().lowercase()

    fun alternatives(ctx: Context, name: String, exclude: Set<String>): List<Channel> {
        val pool = ArrayList<Channel>()
        synchronized(this) { memory.values.forEach { pool.addAll(it) } }
        ctx.cacheDir.listFiles { f -> f.name.startsWith("pl_") }?.forEach { f ->
            try { pool.addAll(parse(f.readText())) } catch (_: Exception) {}
        }
        try { pool.addAll(loadExtras(ctx)) } catch (_: Exception) {}
        val target = norm(name)
        if (target.isBlank()) return emptyList()
        return pool.filter { norm(it.name) == target && it.url !in exclude }
            .distinctBy { it.url }
            .take(5)
    }

    fun search(ctx: Context, term: String, countryCode: String): List<Channel> {
        val pool = ArrayList<Channel>()
        try { pool.addAll(load(ctx, "index")) } catch (_: Exception) {
            try { pool.addAll(load(ctx, "countries/$countryCode")) } catch (_: Exception) {}
        }
        synchronized(this) { memory.values.forEach { pool.addAll(it) } }
        ctx.cacheDir.listFiles { f -> f.name.startsWith("pl_") }?.forEach { f ->
            val key = f.name.removePrefix("pl_").removeSuffix(".m3u")
            if (!memory.containsKey(key.replace('_', '/'))) {
                try { pool.addAll(parse(f.readText())) } catch (_: Exception) {}
            }
        }
        val words = term.lowercase().split(" ").filter { it.isNotBlank() }
        return pool.filter { c -> words.all { c.name.lowercase().contains(it) } }
            .distinctBy { it.url }
            .take(15)
    }
}

object Bridge {
    var action: ((String, String) -> String)? = null
    var play: ((List<Channel>, Int) -> Unit)? = null
    var liveContext: (() -> String)? = null
}
