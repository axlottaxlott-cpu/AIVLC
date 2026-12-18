package com.example.aivlc

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class ChatActivity : AppCompatActivity() {

    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var speakBtn: Button
    private lateinit var talkBtn: Button
    private val history = JSONArray()
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val voiceRequest = 201
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speakReplies = false
    private var talkMode = false

    private val playerVerbs = setOf(
        "PAUSE", "RESUME", "STOP", "NEXT", "PREV", "FULLSCREEN", "EXIT_FULLSCREEN", "PIP",
        "AUDIO_ONLY", "VIDEO", "ASPECT", "VOLUME", "MUTE", "UNMUTE", "TIMER", "SUBTITLES",
        "AUDIO", "FAVORITE", "HIDE_UI", "SHOW_UI", "STATUS", "SPEED", "RECONNECT",
        "RECORD", "STOP_RECORDING", "RECORDINGS", "GUIDE", "FAVORITES", "SETTINGS", "INFO", "HOME", "LANGUAGE", "DTH", "SUBS_ONLINE", "UPDATE", "DATASAVER"
    )
    private val chatVerbs = setOf("SEARCH", "PLAY", "GENRE", "COUNTRY", "WEB", "WORKING")

    private val systemPrompt = """
        You are the voice and chat assistant inside AI VLC, an Android live-TV player with an embedded VLC engine.
        The app can also show an electronic program guide (TV guide, India, now and next) and play catch-up
        for channels whose provider supplies archive links. If a user asks what is on now, or asks for an
        earlier episode, tell them to open All > TV guide, then tap the programme.
        You can control everything in the app. Talk naturally and briefly, like a helpful friend.
        To act, put command lines at the end of your reply, one per line, exactly in this form:
        PLAY: <channel name>        find a channel by name and start playing it
        SEARCH: <channel name>      show matching channels as buttons
        GENRE: <slug>               show channels of a genre. Slugs: ${Playlists.genres.joinToString { it.second }}
        COUNTRY: <country name>     show channels of a country
        (PLAY and SEARCH look through all channels worldwide)
        PAUSE | RESUME | STOP | NEXT | PREV
        FULLSCREEN | EXIT_FULLSCREEN | PIP | HIDE_UI | SHOW_UI
        AUDIO_ONLY | VIDEO
        ASPECT: fit|fill|16:9|4:3
        VOLUME: <0-100> | MUTE | UNMUTE
        TIMER: <minutes, 0 turns it off>
        SUBTITLES: ON | OFF | LIST | <language>   (uses subtitle tracks built into the stream only)
        AUDIO: LIST | <language>
        FAVORITE                    add or remove the current channel
        GUIDE                       open the TV guide (India, now and next)
        FAVORITES                   open the saved channels list
        KIDS                        open free kids channels
        LANGUAGE: <language>        open channels in a language, e.g. Tamil
        SPEED: <0.25-4>             change playback speed
        RECONNECT                   retry the current stream from scratch
        STATUS                      get what is playing, buffer, retries and track info
        You may use several commands. When you need to know the state (for example which subtitles exist), use STATUS or SUBTITLES: LIST and wait for the app result, which arrives as the next message.
        Never invent stream URLs. If a command reports a problem, explain it simply. If the user just wants to chat, give no command lines.
    """.trimIndent()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun smallButton(label: String, onClick: () -> Unit) =
        Button(this, null, 0, R.style.PlayerButton).apply {
            text = label
            isAllCaps = false
            setOnClickListener { onClick() }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("aivlc", Context.MODE_PRIVATE)
        speakReplies = prefs.getBoolean("speak_replies", false)

        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                ttsReady = true
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onError(id: String?) { main.post { if (talkMode) listen() } }
            override fun onDone(id: String?) { main.post { if (talkMode) listen() } }
        })

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0A0A0A"))
            fitsSystemWindows = true
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), 0)
        }
        val title = TextView(this).apply {
            text = "Neo  -  " + (prefs.getString("last_name", null)?.let { "now playing: $it" } ?: "nothing playing")
            setTextColor(Color.WHITE)
            textSize = 13f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(8), 0, 0, 0)
        }
        speakBtn = smallButton(if (speakReplies) "Speak: on" else "Speak: off") { toggleSpeak() }
        talkBtn = smallButton("Talk: off") { toggleTalk() }
        header.addView(title)
        header.addView(speakBtn)
        header.addView(talkBtn)
        

        messages = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(8))
        }
        scroll = ScrollView(this).apply {
            addView(messages)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(6))
        }
        input = EditText(this).apply {
            hint = "Ask or tell me anything"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#666666"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            maxLines = 3
        }
        bar.addView(input)
        bar.addView(smallButton("Mic") { listen() })
        bar.addView(smallButton("Send") { send() })

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#141414"))
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val tabStream = smallButton("Stream") { finish() }
        val tabChat = smallButton("Neo") {}
        tabChat.setTextColor(Color.parseColor("#1A1200"))
        tabChat.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#FFB27A"))
        listOf(tabStream, tabChat).forEach {
            it.textSize = 14f
            it.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            tabs.addView(it)
        }

        root.addView(header)
        root.addView(scroll)
        root.addView(bar)
        root.addView(tabs)
        setContentView(root)

        bubble("Hi, I am Neo. I can find channels, tell you which ones are working, switch genre or country, handle subtitles and audio, change volume, go fullscreen and more. Type, tap Mic, or turn on Talk. Playback continues while you chat; tap Stream to watch.", false)
    }

    private fun toggleSpeak() {
        speakReplies = !speakReplies
        prefs.edit().putBoolean("speak_replies", speakReplies).apply()
        speakBtn.text = if (speakReplies) "Speak: on" else "Speak: off"
        if (!speakReplies) tts?.stop()
    }

    private fun toggleTalk() {
        talkMode = !talkMode
        talkBtn.text = if (talkMode) "Talk: on" else "Talk: off"
        if (talkMode) { listen() } else tts?.stop()
    }

    private fun apiKey() = prefs.getString("gemini_key", "") ?: ""

    private fun askKey() {
        val field = EditText(this).apply {
            hint = "Paste your Google AI Studio key"
            setSingleLine()
            setText(apiKey())
        }
        AlertDialog.Builder(this)
            .setTitle("Gemini API key")
            .setMessage("Get a free key at aistudio.google.com/apikey. It is stored only on this phone.")
            .setView(field)
            .setPositiveButton("Save") { _, _ ->
                prefs.edit().putString("gemini_key", field.text.toString().trim()).apply()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun bubble(text: String, user: Boolean): TextView {
        val tv = TextView(this).apply {
            this.text = text
            textSize = 15f
            setTextColor(if (user) Color.parseColor("#1A1200") else Color.WHITE)
            setBackgroundColor(Color.parseColor(if (user) "#FFB27A" else "#262626"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(6)
            lp.gravity = if (user) Gravity.END else Gravity.START
            lp.marginStart = if (user) dp(48) else 0
            lp.marginEnd = if (user) 0 else dp(48)
            layoutParams = lp
        }
        messages.addView(tv)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
        return tv
    }

    private fun send() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        input.setText("")
        bubble(text, true)
        ask(text, false)
    }

    private fun ask(text: String, followUp: Boolean) {
        if (followUp) {
            bubble(text.removePrefix("[App result]").trim(), false)
            if (talkMode) listen()
            return
        }
        when (val tool = CustomTools.handle(prefs, text)) {
            is CustomTools.Result.Message -> { bubble(tool.text, false); speak(tool.text.lineSequence().first()) }
            is CustomTools.Result.Run -> {
                bubble("Running ${tool.name}...", false)
                tool.steps.forEachIndexed { i, step ->
                    main.postDelayed({ handleReply(LocalAI.reply(step), false) }, i * 2500L)
                }
            }
            null -> handleReply(LocalAI.reply(text), false)
        }
    }

    private fun handleReply(reply: String, followUp: Boolean) {
        val cmdRegex = Regex("^([A-Z_]+)\\s*(?::\\s*(.*))?$")
        val commands = ArrayList<Pair<String, String>>()
        val textLines = ArrayList<String>()
        for (line in reply.lines()) {
            val m = cmdRegex.find(line.trim())
            val verb = m?.groupValues?.get(1)
            if (m != null && verb != null && (verb in playerVerbs || verb in chatVerbs)) {
                commands.add(verb to (m.groupValues[2]))
            } else textLines.add(line)
        }
        val shown = textLines.joinToString("\n").trim()
        if (shown.isNotEmpty()) {
            bubble(shown, false)
            speak(shown)
        } else if (talkMode && commands.isEmpty()) listen()

        val infos = StringBuilder()
        for ((verb, arg) in commands) {
            when (verb) {
                "SEARCH", "PLAY", "GENRE", "COUNTRY" -> runChatCommand(verb, arg)
                "WEB" -> runKnowledge(arg)
                "WORKING" -> runWorking(arg)
                else -> {
                    val r = Bridge.action?.invoke(verb, arg) ?: "The player is not available."
                    if (verb in setOf("FULLSCREEN", "PIP", "SHOW_UI", "HIDE_UI", "EXIT_FULLSCREEN", "RECORDINGS", "GUIDE", "FAVORITES", "SETTINGS", "INFO", "HOME", "LANGUAGE", "DTH", "SUBS_ONLINE")) main.postDelayed({ finish() }, 600)
                    if (r.isNotBlank()) infos.append(verb).append(": ").append(r).append("\n")
                }
            }
        }
        if (infos.isNotEmpty() && !followUp) ask("[App result]\n$infos", true)
        else if (infos.isNotEmpty()) bubble(infos.toString().trim(), false)
    }

    private fun runWorking(arg: String) {
        val term = arg.trim().lowercase()
        val genre = Playlists.genres.firstOrNull { it.second == term || it.first.equals(term, true) }
        val country = prefs.getString("country", "in") ?: "in"
        val path = if (genre != null) "categories/${genre.second}" else "countries/$country"
        val label = genre?.first ?: (prefs.getString("country_name", "your country") ?: "your country")
        val note = bubble("Neo is testing $label channels...", false)
        executor.execute {
            try {
                val list = Playlists.load(applicationContext, path).take(80)
                if (list.isEmpty()) {
                    main.post { note.text = "No $label channels are listed." }
                    return@execute
                }
                val alive = Playlists.probe(list) { done, total ->
                    if (done % 10 == 0) main.post { note.text = "Neo is testing $label channels... $done/$total" }
                }
                main.post {
                    messages.removeView(note)
                    if (alive.isEmpty()) bubble("None of the ${list.size} $label channels I tested are responding right now.", false)
                    else {
                        val msg = "${alive.size} of ${list.size} $label channels are working right now. Tap one to play."
                        bubble(msg, false)
                        speak(msg)
                        showResults(alive)
                    }
                }
            } catch (e: Exception) {
                main.post { note.text = "Could not test channels: ${e.message}" }
            }
        }
    }

    private fun runKnowledge(query: String) {
        val note = bubble("Looking up $query...", false)
        executor.execute {
            val answer = try { Knowledge.lookup(query) } catch (e: Exception) { "I could not look that up. Check your internet connection." }
            main.post { note.text = answer; speak(answer); if (talkMode) listen() }
        }
    }

    private fun runChatCommand(verb: String, arg: String) {
        val term = arg.trim()
        val country = prefs.getString("country", "in") ?: "in"
        val note = bubble(
            when (verb) { "GENRE" -> "Loading $term channels..."; "COUNTRY" -> "Loading $term channels..."; else -> "Searching for $term..." },
            false
        )
        executor.execute {
            try {
                val list: List<Channel> = when (verb) {
                    "GENRE" -> Playlists.load(applicationContext, "categories/${term.lowercase()}").take(20)
                    "COUNTRY" -> {
                        val hit = Playlists.countries.firstOrNull { it.first.equals(term, true) || it.second.equals(term, true) }
                        if (hit == null) emptyList() else {
                            prefs.edit().putString("country", hit.second).putString("country_name", hit.first).apply()
                            Playlists.load(applicationContext, "countries/${hit.second}").take(20)
                        }
                    }
                    else -> Playlists.search(applicationContext, term, country)
                }
                main.post {
                    messages.removeView(note)
                    if (list.isEmpty()) {
                        bubble("I could not find \"$term\". Try another name, or load that country or genre first.", false)
                    } else if (verb == "PLAY") {
                        Bridge.play?.invoke(list, 0)
                        finish()
                    } else showResults(list)
                }
            } catch (e: Exception) {
                main.post { note.text = "Could not load: ${e.message}" }
            }
        }
    }

    private fun showResults(list: List<Channel>) {
        list.forEachIndexed { i, ch ->
            messages.addView(smallButton("Play: ${ch.name}") {
                Bridge.play?.invoke(list, i)
                finish()
            })
        }
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun speak(text: String) {
        if ((speakReplies || talkMode) && ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply")
        } else if (talkMode) listen()
    }

    private fun listen() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a channel or command")
        }
        try {
            startActivityForResult(intent, voiceRequest)
        } catch (e: Exception) {
            talkMode = false
            talkBtn.text = "Talk: off"
            bubble("No speech recognition app found on this phone", false)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != voiceRequest) return
        val text = if (resultCode == Activity.RESULT_OK)
            data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
        if (!text.isNullOrBlank()) {
            input.setText(text)
            send()
        } else if (talkMode) {
            talkMode = false
            talkBtn.text = "Talk: off"
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        tts?.stop()
        tts?.shutdown()
        executor.shutdown()
    }
}
