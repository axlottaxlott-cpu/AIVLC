package com.example.aivlc

/** Neo, the on-device assistant. No cloud, no API key. Turns plain sentences into player commands. */
object LocalAI {

    private val playWords = listOf("play ", "watch ", "open ", "put on ", "switch to ", "tune to ", "go to ", "start ")
    private val searchWords = listOf("search ", "find ", "look for ", "show me ", "list ")
    private val filler = Regex("\\b(please|the|channel|channels|a|an|for|me|on|tv|live)\\b")

    private fun clean(s: String) = s.replace(filler, " ").replace(Regex("\\s+"), " ").trim()

    fun reply(input: String): String {
        val t = input.trim().lowercase().trimEnd('.', '!', '?')
            .replace(Regex("^(?:hey |hi |ok |okay )?neo[,:]?\\s*"), "")
        if (t.isEmpty()) return "Say or type what you want to watch."

        Regex("(?:volume|set volume to|volume to)\\s*(\\d{1,3})").find(t)?.let {
            return "Volume set.\nVOLUME: ${it.groupValues[1].toInt().coerceIn(0, 100)}"
        }
        Regex("(?:sleep|timer|stop (?:in|after))\\D*(\\d{1,3})").find(t)?.let {
            return "Sleep timer set for ${it.groupValues[1]} minutes.\nTIMER: ${it.groupValues[1]}"
        }
        if (Regex("(?:timer|sleep).*(off|cancel)|cancel.*timer").containsMatchIn(t)) return "Timer off.\nTIMER: 0"
        Regex("speed\\D*(\\d(?:\\.\\d+)?)").find(t)?.let { return "Speed ${it.groupValues[1]}x.\nSPEED: ${it.groupValues[1]}" }

        help(t)?.let { return it }
        if (Regex("\\b(working|alive|live now|online|available)\\b").containsMatchIn(t) && !t.contains("not working") && !t.contains("isn't")
            && (t.contains("which") || t.contains("what") || t.contains("show") || t.contains("list") || t.contains("test") || t.contains("check"))) {
            val slug = Playlists.genres.firstOrNull { t.contains(it.first.lowercase()) || t.contains(it.second) }?.second
                ?: if (t.contains("movie") || t.contains("film")) "movies" else "country"
            return "Testing channels.\nWORKING: $slug"
        }
        Regex("^is\\s+(.+?)\\s+(?:working|live|available|down|online)$").find(t)?.let {
            val q = clean(it.groupValues[1])
            if (q.isNotBlank()) return "Trying $q.\nPLAY: $q"
        }
        if (Regex("\\b(recommend|suggest|something to watch|good)\\b").containsMatchIn(t) && (t.contains("movie") || t.contains("film")))
            return "Here are movie channels.\nGENRE: movies"
        if (t.contains("which channel") || t.contains("what channel") || t.contains("current channel") || t.contains("what is this")) return "STATUS"
        when {
            Regex("stop (?:the )?record").containsMatchIn(t) -> return "STOP_RECORDING"
            t.contains("my recordings") || t.contains("show recordings") || t.contains("saved recordings") || t == "recordings" || t.contains("downloads") -> return "RECORDINGS"
            t.startsWith("record") || t.contains("record this") || t.contains("download this") || t.contains("save this channel") || t.contains("start recording") -> return "RECORD"
            t.contains("tv guide") || t.contains("programme guide") || t.contains("what's on") || t.contains("whats on") || t == "guide" -> return "Opening the guide.\nGUIDE"
            (t.contains("favourites") || t.contains("favorites")) && (t.contains("show") || t.contains("open") || t.contains("list") || t.startsWith("my ")) -> return "Your favourites.\nFAVORITES"
            t.contains("settings") -> return "Opening settings.\nSETTINGS"
            t.contains("playback info") || t.contains("stream info") || t.contains("channel info") -> return "INFO"
            t.contains("go home") || t == "home" || t.contains("home screen") -> return "HOME"
            t.contains("language") && (t.contains("filter") || t.contains("change") || t.contains("choose")) -> return "LANGUAGE"
            t.contains("dth") || t.contains("tata play") -> return "DTH"
            t.contains("online subtitle") || t.contains("download subtitle") || t.contains("find subtitle") -> return "SUBS_ONLINE"
            t.contains("update") && t.contains("app") || t.contains("check for update") -> return "UPDATE"
            t.contains("data saver") || t.contains("save data") || t.contains("save mobile data") -> return "DATASAVER"
            t in setOf("pause", "pause it", "hold on") -> return "Paused.\nPAUSE"
            t in setOf("resume", "continue", "play", "unpause") -> return "Resuming.\nRESUME"
            t in setOf("stop", "stop it", "stop playing", "stop playback") -> return "Stopped.\nSTOP"
            t.contains("next") -> return "Next channel.\nNEXT"
            t.contains("previous") || t == "back" || t.contains("last channel") -> return "Previous channel.\nPREV"
            t.contains("exit full") || t.contains("leave full") || t.contains("small screen") -> return "Leaving fullscreen.\nEXIT_FULLSCREEN"
            t.contains("fullscreen") || t.contains("full screen") -> return "Fullscreen.\nFULLSCREEN"
            t.contains("picture in picture") || t == "pip" || t.contains("floating") -> return "Picture in picture.\nPIP"
            t.contains("unmute") -> return "Unmuted.\nUNMUTE"
            t.contains("mute") -> return "Muted.\nMUTE"
            t.contains("audio only") || t.contains("radio mode") || t.contains("only audio") -> return "Audio only.\nAUDIO_ONLY"
            t.contains("show video") || t.contains("video back") || t == "video" -> return "Video on.\nVIDEO"
            t.contains("16:9") -> return "Aspect 16:9.\nASPECT: 16:9"
            t.contains("4:3") -> return "Aspect 4:3.\nASPECT: 4:3"
            t.contains("fill") && t.contains("screen") -> return "Fill.\nASPECT: FILL"
            t.contains("subtitle") || t.contains("caption") ->
                return if (t.contains("off") || t.contains("disable")) "Subtitles off.\nSUBTITLES: OFF"
                else if (t.contains("list") || t.contains("which")) "SUBTITLES: LIST"
                else "Subtitles on.\nSUBTITLES: ON"
            t.contains("favourite") || t.contains("favorite") -> return "Done.\nFAVORITE"
            t.contains("reconnect") || t.contains("refresh") || t.contains("not working") || t.contains("buffering") ->
                return "Reconnecting.\nRECONNECT"
            t.contains("hide controls") || t.contains("hide ui") -> return "Hidden.\nHIDE_UI"
            t.contains("what") && (t.contains("playing") || t.contains("watching")) || t.contains("status") || t.contains("why") && t.contains("stop") ->
                return "STATUS"
            t.contains("audio") && (t.contains("list") || t.contains("track") || t.contains("language")) -> return "AUDIO: LIST"
        }

        for ((name, slug) in Playlists.genres) {
            val base = name.lowercase()
            val single = if (base != "news" && base.endsWith("s")) base.dropLast(1) else base
            if (Regex("\\b(?:$base|$single|$slug)\\b").containsMatchIn(t)) {
                if (!playWords.any { t.startsWith(it) && clean(t.removePrefix(it)).length > name.length + 3 })
                    return "Loading $name channels.\nGENRE: $slug"
            }
        }
        Regex("(?:from|in)\\s+([a-z ]+)$").find(t)?.let { m ->
            val c = m.groupValues[1].trim()
            Playlists.countries.firstOrNull { it.first.equals(c, true) || it.second.equals(c, true) }?.let {
                return "Loading ${it.first} channels.\nCOUNTRY: ${it.first}"
            }
        }

        for (w in searchWords) if (t.startsWith(w)) {
            val q = clean(t.removePrefix(w))
            if (q.isNotBlank()) return "Searching for $q.\nSEARCH: $q"
        }
        for (w in playWords) if (t.startsWith(w)) {
            val q = clean(t.removePrefix(w))
            if (q.isNotBlank()) return "Playing $q.\nPLAY: $q"
        }
        Regex("^(?:who is|who was|what is|what are|what was|tell me about|explain|define|meaning of|history of)\\s+(.+)").find(t)?.let {
            return "WEB: ${it.groupValues[1].trim()}"
        }
        if (t.split(" ").size <= 4) return "Looking for ${clean(t)}.\nPLAY: ${clean(t)}"
        return "I can play a channel by name, open a genre or country, and control the player. " +
            "Try: play Sun TV, news channels, channels from India, pause, volume 40, sleep timer 30."
    }

    private fun help(t: String): String? = when {
        t.contains("how") && t.contains("update") -> "The app checks for new versions when it opens. You can also say \"check for updates\". Android asks you to approve the install."
        t.contains("paid") && (t.contains("channel") || t.contains("dth")) || t.contains("hotstar") && t.contains("channel") ->
            "Paid DTH channels have no public streams. AI VLC opens the provider's own app for them, or plays them if your provider gives you an authorised IPTV playlist."
        t.contains("catch up") || t.contains("catchup") -> "Catch-up works only on channels whose playlist includes archive links. Open the TV guide and tap an earlier programme."
        t.contains("background") && (t.contains("play") || t.contains("audio")) -> "Audio keeps playing when you leave the app, with a notification to pause, skip or stop."
        t.contains("dead") || t.contains("not loading") || t.contains("black screen") -> "Free streams go offline often. Say \"reconnect\", try the next channel, or run the playlist health check from the channel menu."
        t.contains("what can you do") || t.contains("help") || t.contains("commands") ->
            "I can play channels, open genres and countries, control volume, timer, speed, aspect, audio and subtitles, open the guide, favourites and settings, toggle data saver, check for updates, and look up facts. Try: play Sun TV, news channels, channels from India, volume 40, who is A R Rahman."
        t.contains("who are you") || t.contains("your name") -> "I am Neo, the AI VLC assistant. I run on your phone, with no cloud account needed."
        else -> null
    }
}
