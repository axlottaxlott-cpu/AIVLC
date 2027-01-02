package com.example.aivlc

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import org.json.JSONArray
import org.json.JSONObject
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var libVLC: LibVLC
    private lateinit var mediaPlayer: MediaPlayer
    private lateinit var videoLayout: VLCVideoLayout
    private lateinit var status: TextView
    private lateinit var chatContainer: LinearLayout
    private lateinit var controlsBar: LinearLayout
    private lateinit var playPauseButton: Button

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sleepHandler = Handler(Looper.getMainLooper())
    private val debugHandler = Handler(Looper.getMainLooper())
    private var sleepRunnable: Runnable? = null

    private lateinit var prefs: SharedPreferences

    private var isFullscreen = false
    private var isChatHidden = false
    private var isAudioOnly = false
    private var aspectIndex = 0
    private var lastUrl: String? = null
    private var retryCount = 0
    private var currentPlaylist: List<Channel> = emptyList()
    private var currentIndex = -1

    private var bufferMs = 1000
    private var hwDecoding = true
    private var autoPlay = false
    private var maxRetries = 3
    private var keepScreenOn = true
    private var showDebug = false
    private var playerState = "IDLE"
    private lateinit var debugOverlay: TextView
    private lateinit var overlayMenu: Button
    private lateinit var tabBar: LinearLayout
    private var savedVolume = 100
    private val chatRequest = 102
    private var skipCount = 0
    private val triedUrls = HashSet<String>()
    private var lastRef: String? = null
    private var lastUa: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_AIVLC)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        prefs = getSharedPreferences("aivlc", Context.MODE_PRIVATE)

        videoLayout = findViewById(R.id.videoLayout)
        status = findViewById(R.id.status)
        chatContainer = findViewById(R.id.chatContainer)
        controlsBar = findViewById(R.id.controlsBar)
        playPauseButton = findViewById(R.id.playPauseButton)
        debugOverlay = findViewById(R.id.debugOverlay)
        setupDashboard()
        wireAudioService()
        checkForUpdates(true)

        ViewCompat.setOnApplyWindowInsetsListener(chatContainer) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, 0, 0, bars.bottom)
            insets
        }

        val tabChat = findViewById<Button>(R.id.tabChat)
        findViewById<Button>(R.id.tabStream).setOnClickListener { showDashboard(true) }
        findViewById<Button>(R.id.tabLive).setOnClickListener { showDashboard(true); showAllMenu() }
        findViewById<Button>(R.id.tabGuide).setOnClickListener { showDashboard(true); showTvGuide() }
        findViewById<Button>(R.id.tabList).setOnClickListener { showDashboard(true); showFavorites() }
        findViewById<Button>(R.id.tabSettings).setOnClickListener { showDashboard(true); showSettings() }
        tabBar = findViewById(R.id.tabBar)
        val genre = findViewById<Button>(R.id.genreButton)
        val allCh = findViewById<Button>(R.id.allButton)
        val dth = findViewById<Button>(R.id.dthButton)
        val stop = findViewById<Button>(R.id.stopButton)
        val fullscreen = findViewById<Button>(R.id.fullscreenButton)
        val channels = findViewById<Button>(R.id.channelsButton)
        val country = findViewById<Button>(R.id.countryButton)
        val prev = findViewById<Button>(R.id.prevButton)
        val next = findViewById<Button>(R.id.nextButton)
        val favorites = findViewById<Button>(R.id.favoritesButton)
        val audio = findViewById<Button>(R.id.audioButton)
        val subtitles = findViewById<Button>(R.id.subtitleButton)
        val aspect = findViewById<Button>(R.id.aspectButton)
        val timer = findViewById<Button>(R.id.timerButton)
        val settings = findViewById<Button>(R.id.settingsButton)
        val info = findViewById<Button>(R.id.infoButton)
        val pip = findViewById<Button>(R.id.pipButton)
        val volumeBar = findViewById<SeekBar>(R.id.volumeBar)
        overlayMenu = findViewById(R.id.overlayMenu)

        loadSettings()
        applyKeepScreen()

        createPlayer()
        mediaPlayer.volume = prefValue("volume", 100)
        volumeBar.progress = prefValue("volume", 100)

        tabChat.setOnClickListener { openChat() }
        genre.setOnClickListener { showGenrePicker() }
        dth.setOnClickListener { showDthPicker() }
        allCh.setOnClickListener { showAllMenu() }
        overlayMenu.setOnClickListener { toggleControls() }
        Bridge.action = { cmd, arg -> doAction(cmd, arg) }
        Bridge.liveContext = { liveContext() }
        Bridge.play = { list, index ->
            currentPlaylist = list
            currentIndex = index
            playChannel(list[index])
        }

        playPauseButton.setOnClickListener {
            if (mediaPlayer.isPlaying) {
                mediaPlayer.pause()
                playPauseButton.text = "Play"
            } else {
                mediaPlayer.play()
                playPauseButton.text = "Pause"
            }
        }

        stop.setOnClickListener {
            mediaPlayer.stop()
            playPauseButton.text = "Play"
            status.text = "Stopped"
        }

        fullscreen.setOnClickListener { setFullscreen(!isFullscreen) }
        channels.setOnClickListener { showChannels() }
        country.setOnClickListener { showCountryPicker() }
        prev.setOnClickListener { switchChannel(-1) }
        next.setOnClickListener { switchChannel(1) }
        favorites.setOnClickListener { showFavorites() }
        audio.setOnClickListener { showAudioOptions() }
        subtitles.setOnClickListener { showSubtitleOptions() }
        aspect.setOnClickListener { cycleAspect() }
        timer.setOnClickListener { showSleepTimer() }
        settings.setOnClickListener { showSettings() }
        info.setOnClickListener { showInfo() }
        pip.setOnClickListener { enterPip() }

        volumeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                mediaPlayer.volume = progress
                prefs.edit().putInt("volume", progress).apply()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        videoLayout.setOnClickListener {
            if (isFullscreen) {
                val shown = controlsBar.visibility == View.VISIBLE
                controlsBar.visibility = if (shown) View.GONE else View.VISIBLE
            }
        }

        lastRef = prefs.getString("last_ref", null)
        lastUa = prefs.getString("last_ua", null)
        val saved = prefs.getString("last_url", null)
        val savedName = prefs.getString("last_name", null)
        if (autoPlay && !saved.isNullOrEmpty()) {
            status.text = "Resuming ${savedName ?: "last channel"}..."
            mainHandler.postDelayed({ playStream(saved, false, savedName, lastRef, lastUa) }, 800)
        }
        executor.execute {
            try { Playlists.load(applicationContext, "countries/${prefs.getString("country", "in")}") } catch (_: Exception) {}
        }
    }

    private fun openChat() = startActivityForResult(Intent(this, ChatActivity::class.java), chatRequest)

    private fun toggleControls() {
        val show = controlsBar.visibility != View.VISIBLE
        controlsBar.visibility = if (show) View.VISIBLE else View.GONE
        if (!isFullscreen) chatContainer.visibility = if (show) View.VISIBLE else View.GONE
        overlayMenu.text = if (show) "Hide" else "Menu"
    }

    private fun setAspect(index: Int) {
        val modes = listOf(
            "Fit" to MediaPlayer.ScaleType.SURFACE_BEST_FIT,
            "Fill" to MediaPlayer.ScaleType.SURFACE_FILL,
            "16:9" to MediaPlayer.ScaleType.SURFACE_16_9,
            "4:3" to MediaPlayer.ScaleType.SURFACE_4_3
        )
        aspectIndex = index
        val (label, scale) = modes[index]
        mediaPlayer.videoScale = scale
        status.text = "Video: $label"
        findViewById<Button>(R.id.aspectButton).text = label
    }

    private fun doAction(cmd: String, arg: String): String {
        val a = arg.trim()
        return when (cmd) {
            "PAUSE" -> { mediaPlayer.pause(); playPauseButton.text = "Play"; "" }
            "RESUME" -> { mediaPlayer.play(); playPauseButton.text = "Pause"; "" }
            "STOP" -> {
                mediaPlayer.stop()
                AudioService.stop(applicationContext)
                playPauseButton.text = "Play"
                status.text = "Stopped"
                ""
            }
            "NEXT", "PREV" -> {
                if (currentPlaylist.isEmpty()) "No channel list is loaded. Ask the user for a genre, country or channel first."
                else { switchChannel(if (cmd == "NEXT") 1 else -1); "" }
            }
            "FULLSCREEN" -> { setFullscreen(true); "" }
            "EXIT_FULLSCREEN" -> { setFullscreen(false); "" }
            "PIP" -> { enterPip(); "" }
            "AUDIO_ONLY" -> { if (!isAudioOnly) toggleAudioOnly(); "" }
            "VIDEO" -> { if (isAudioOnly) toggleAudioOnly(); "" }
            "HIDE_UI" -> { if (controlsBar.visibility == View.VISIBLE) toggleControls(); "" }
            "SHOW_UI" -> { if (controlsBar.visibility != View.VISIBLE) toggleControls(); "" }
            "ASPECT" -> {
                val idx = when (a.lowercase()) { "fit" -> 0; "fill" -> 1; "16:9" -> 2; "4:3" -> 3; else -> (aspectIndex + 1) % 4 }
                setAspect(idx); ""
            }
            "VOLUME" -> {
                val v = a.filter { it.isDigit() }.toIntOrNull()?.coerceIn(0, 100)
                if (v == null) "Volume needs a number from 0 to 100" else {
                    mediaPlayer.volume = v
                    findViewById<SeekBar>(R.id.volumeBar).progress = v
                    ""
                }
            }
            "MUTE" -> { savedVolume = mediaPlayer.volume.takeIf { it > 0 } ?: 100; mediaPlayer.volume = 0; findViewById<SeekBar>(R.id.volumeBar).progress = 0; "" }
            "UNMUTE" -> { mediaPlayer.volume = savedVolume; findViewById<SeekBar>(R.id.volumeBar).progress = savedVolume; "" }
            "TIMER" -> { setSleepTimer(a.filter { it.isDigit() }.toIntOrNull() ?: 0); "" }
            "FAVORITE" -> {
                val url = lastUrl
                if (url == null) "Nothing is playing" else {
                    val added = toggleFavorite(Channel(prefs.getString("last_name", url) ?: url, url, "", lastRef, null, null, 0, null, lastUa))
                    status.text = if (added) "Added to favorites" else "Removed from favorites"
                    ""
                }
            }
            "SUBTITLES" -> {
                val tracks = embeddedSubtitles()
                val names = tracks.joinToString { it.name }
                when {
                    a.equals("OFF", true) -> { mediaPlayer.setSpuTrack(-1); status.text = "Subtitles off"; "" }
                    tracks.isEmpty() -> "This channel has no built-in subtitle tracks, so subtitles cannot be shown."
                    a.isBlank() || a.equals("ON", true) || a.equals("LIST", true) -> {
                        if (a.equals("ON", true)) autoSelectSubtitle()
                        "Available subtitle tracks: $names"
                    }
                    else -> {
                        val hit = tracks.firstOrNull { it.name.contains(a, true) }
                        if (hit == null) "No subtitle track matches \"$a\". Available: $names"
                        else { mediaPlayer.setSpuTrack(hit.id); status.text = "Subtitles: ${hit.name}"; "" }
                    }
                }
            }
            "AUDIO" -> {
                val tracks = mediaPlayer.audioTracks?.filter { it.id >= 0 } ?: emptyList()
                val names = tracks.joinToString { it.name }
                if (tracks.isEmpty()) "No audio tracks available yet."
                else if (a.isBlank() || a.equals("LIST", true)) "Available audio tracks: $names"
                else {
                    val hit = tracks.firstOrNull { it.name.contains(a, true) }
                    if (hit == null) "No audio track matches \"$a\". Available: $names"
                    else { mediaPlayer.setAudioTrack(hit.id); status.text = "Audio: ${hit.name}"; "" }
                }
            }
            "GUIDE", "TVGUIDE" -> { showTvGuide(); "" }
            "FAVORITES" -> { showFavorites(); "" }
            "KIDS" -> { loadKidsFree(); "" }
            "LANGUAGE" -> {
                val hit = languageList.firstOrNull {
                    it.first.equals(a, true) || it.second.equals(a, true) || it.first.contains(a, true)
                }
                if (hit == null) "No language matches \"$a\"" else {
                    loadPlaylist("languages/${hit.second}", "${hit.first} channels"); ""
                }
            }
            "SPEED" -> {
                val rate = a.toFloatOrNull()
                if (rate == null || rate < 0.25f || rate > 4f) "Speed must be between 0.25 and 4"
                else { mediaPlayer.rate = rate; status.text = "Speed ${rate}x"; "" }
            }
            "RECORD" -> if (isRec) "Already recording." else toggleRecording()
            "STOP_RECORDING" -> if (isRec) toggleRecording() else "Nothing is being recorded."
            "RECORDINGS" -> { showRecordings(); "" }
            "GUIDE" -> { showTvGuide(); "" }
            "FAVORITES" -> { showFavorites(); "" }
            "SETTINGS" -> { showSettings(); "" }
            "INFO" -> { showInfo(); "" }
            "HOME" -> { showDashboard(true); "" }
            "LANGUAGE" -> { showLanguagePicker(); "" }
            "DTH" -> { showDthPicker(); "" }
            "SUBS_ONLINE" -> { findSubtitlesOnline(); "" }
            "UPDATE" -> { checkForUpdates(false); "Checking for updates." }
            "DATASAVER" -> {
                val on = !prefs.getBoolean("data_saver", false)
                prefs.edit().putBoolean("data_saver", on).apply()
                "Data saver is now ${if (on) "on" else "off"}."
            }
            "RECONNECT" -> { retryCount = 0; lastUrl?.let { playStream(it, false, prefs.getString("last_name", "") ?: "") }; "" }
            "STATUS" -> {
                val subs = embeddedSubtitles().joinToString { it.name }.ifEmpty { "none" }
                val aud = mediaPlayer.audioTracks?.filter { it.id >= 0 }?.joinToString { it.name }?.ifEmpty { "none" } ?: "none"
                "Now playing: ${prefs.getString("last_name", "nothing")}; state $playerState; volume ${mediaPlayer.volume}; " +
                    "fullscreen $isFullscreen; audio-only $isAudioOnly; subtitle tracks: $subs; audio tracks: $aud; " +
                    "channels in current list: ${currentPlaylist.size}; " +
                    "buffer ${bufferMs}ms; retries $retryCount/$maxRetries; speed ${mediaPlayer.rate}x; " +
                    "network ${if (isOnline()) "online" else "offline"}; guide available"
            }
            else -> "Unknown action $cmd"
        }
    }

    private fun createPlayer() {
        libVLC = LibVLC(this, arrayListOf(
            "--network-caching=$bufferMs",
            "--live-caching=$bufferMs",
            "--clock-jitter=0",
            "--clock-synchro=0",
            "--drop-late-frames",
            "--skip-frames",
            "--http-reconnect",
            "--no-audio-time-stretch",
            "--adaptive-logic=lowest"
        ))
        mediaPlayer = MediaPlayer(libVLC)
        mediaPlayer.attachViews(videoLayout, null, false, false)
        mediaPlayer.setEventListener { event ->
            if (event.type == MediaPlayer.Event.Playing) {
                retryCount = 0
                skipCount = 0
                playerState = "PLAYING"
                updateDebug()
                mainHandler.postDelayed({ autoSelectSubtitle() }, 2500)
            }
            if (event.type == MediaPlayer.Event.EncounteredError) {
                playerState = "ERROR"
                updateDebug()
                val url = lastUrl
                if (url != null && retryCount < maxRetries) {
                    retryCount++
                    mainHandler.post {
                        status.text = "Stream lost - reconnecting ($retryCount/$maxRetries)..."
                        playerState = "RECONNECTING"
                        updateDebug()
                    }
                    mainHandler.postDelayed({ playStream(url, true) }, 1500)
                } else {
                    val name = prefs.getString("last_name", null)
                    executor.execute {
                        val alt = if (name != null) Playlists.alternatives(applicationContext, name, triedUrls).firstOrNull() else null
                        mainHandler.post {
                            if (alt != null) {
                                triedUrls.add(alt.url)
                                status.text = "Stream failed - trying a backup source for ${name}..."
                                playStream(alt.url, false, name, alt.referrer, alt.userAgent)
                            } else if (currentPlaylist.size > 1 && skipCount < 8) {
                                skipCount++
                                status.text = "Channel not working - trying the next one ($skipCount/8)..."
                                switchChannel(1)
                            } else {
                                status.text = "Stream failed. Try another channel."
                                playerState = "GAVE UP"
                                updateDebug()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun recreatePlayer() {
        val resumeUrl = lastUrl
        mediaPlayer.stop()
        AudioService.stop(applicationContext)
        mediaPlayer.detachViews()
        mediaPlayer.release()
        libVLC.release()
        createPlayer()
        mediaPlayer.volume = prefValue("volume", 100)
        if (resumeUrl != null) {
            playStream(resumeUrl, true, prefs.getString("last_name", null), lastRef, lastUa)
        }
    }

    private fun loadSettings() {
        bufferMs = prefs.getInt("buffer2", 1000)
        hwDecoding = prefs.getBoolean("hw", true)
        autoPlay = prefs.getBoolean("autoplay", false)
        maxRetries = prefs.getInt("retries", 3)
        keepScreenOn = prefs.getBoolean("keep_screen", false)
    }

    private fun applyKeepScreen() {
        if (keepScreenOn) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private val debugTick = object : Runnable {
        override fun run() {
            if (showDebug) {
                updateDebug()
                debugHandler.postDelayed(this, 1000)
            }
        }
    }

    private fun shortUrl(url: String?): String {
        if (url.isNullOrBlank()) return "-"
        val cleaned = url.substringAfter("://", url)
        return if (cleaned.length > 40) cleaned.take(37) + "..." else cleaned
    }

    private fun updateDebug() {
        if (!::debugOverlay.isInitialized) return
        debugOverlay.visibility = if (showDebug) View.VISIBLE else View.GONE
        if (!showDebug) return
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        debugOverlay.text = "RETRY $retryCount/$maxRetries  $playerState\n" +
            "BUF ${bufferMs}ms  $time\n" +
            "URL ${shortUrl(lastUrl)}"
    }

    private var wasPlayingBeforePip = false
    private var inPip = false

    private fun isPlayingNow(): Boolean = try { mediaPlayer.isPlaying } catch (e: Exception) { false }

    private fun enterPip() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) {
            status.text = "Picture-in-picture needs Android 8 or newer"
            return
        }
        if (!isPlayingNow()) {
            status.text = "Start a channel before using picture-in-picture"
            return
        }
        val builder = android.app.PictureInPictureParams.Builder()
            .setAspectRatio(android.util.Rational(16, 9))
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(true)
                .setSeamlessResizeEnabled(true)
        }
        try {
            enterPictureInPictureMode(builder.build())
        } catch (e: Exception) {
            status.text = "Could not enter picture-in-picture: ${e.message}"
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isPlayingNow() && !inPip) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            wasPlayingBeforePip = isPlayingNow()
            controlsBar.visibility = View.GONE
            chatContainer.visibility = View.GONE
            overlayMenu.visibility = View.GONE
            findViewById<View>(R.id.tabBar).visibility = View.GONE
            status.visibility = View.GONE
            debugOverlay.visibility = View.GONE
        } else {
            controlsBar.visibility = View.VISIBLE
            overlayMenu.visibility = View.VISIBLE
            findViewById<View>(R.id.tabBar).visibility = View.VISIBLE
            status.visibility = View.VISIBLE
            if (wasPlayingBeforePip) mediaPlayer.play()
        }
    }

    private fun showInfo() {
        val audioNames = mediaPlayer.audioTracks?.joinToString { it.name } ?: "none"
        val subNames = mediaPlayer.spuTracks?.joinToString { it.name } ?: "none"
        val info = """
            State: $playerState
            Retry: $retryCount / $maxRetries
            Buffer: $bufferMs ms
            Hardware decoding: ${if (hwDecoding) "On" else "Off"}
            Audio tracks: $audioNames
            Subtitles: $subNames

            URL:
            ${lastUrl ?: "no stream yet"}
        """.trimIndent()

        AlertDialog.Builder(this)
            .setTitle("Playback info")
            .setMessage(info)
            .setPositiveButton("Copy URL") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Stream URL", lastUrl ?: ""))
                status.text = "URL copied"
            }
            .setNegativeButton("Close", null)
            .show()
    }



    private fun isOnline(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isMobileData(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)
    }

    private fun hasPin(): Boolean = !prefs.getString("pin_hash", null).isNullOrBlank()

    private fun hashPin(pin: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(pin.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun setOrChangePin() {
        val input = EditText(this)
        input.inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        input.hint = "4 to 6 digits"
        input.filters = arrayOf(android.text.InputFilter.LengthFilter(6))
        AlertDialog.Builder(this)
            .setTitle(if (hasPin()) "Change parental PIN" else "Set parental PIN")
            .setMessage("Used to unlock paid channels and protected lists.")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val pin = input.text.toString().trim()
                if (pin.length < 4) { status.text = "PIN must be at least 4 digits" }
                else {
                    prefs.edit().putString("pin_hash", hashPin(pin)).apply()
                    status.text = "Parental PIN saved"
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun promptPin(reason: String, onSuccess: () -> Unit) {
        if (!hasPin()) { onSuccess(); return }
        val input = EditText(this)
        input.inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        input.hint = "PIN"
        AlertDialog.Builder(this)
            .setTitle("Parental lock")
            .setMessage(reason)
            .setView(input)
            .setPositiveButton("Unlock") { _, _ ->
                val expected = prefs.getString("pin_hash", "") ?: ""
                if (hashPin(input.text.toString().trim()) == expected) onSuccess()
                else status.text = "Wrong PIN"
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSettings() {
        val items = arrayOf(
            "Network buffer: $bufferMs ms",
            "Hardware decoding: ${if (hwDecoding) "On" else "Off"}",
            "Auto-play last channel: ${if (autoPlay) "On" else "Off"}",
            "Reconnect attempts: $maxRetries",
            "Keep screen on: ${if (keepScreenOn) "On" else "Off"}",
            "Debug overlay: ${if (showDebug) "On" else "Off"}",
            "Parental PIN: ${if (hasPin()) "Set" else "Not set"}",
            "Ask PIN for paid channels: ${if (prefs.getBoolean("pin_paid", true)) "On" else "Off"}",
            "Data saver (no logos on mobile data): ${if (prefs.getBoolean("data_saver", false)) "On" else "Off"}",
            "Fast start buffer: ${bufferMs} ms"
        )
        AlertDialog.Builder(this)
            .setTitle("Playback settings")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> pickBuffer()
                    1 -> {
                        hwDecoding = !hwDecoding
                        prefs.edit().putBoolean("hw", hwDecoding).apply()
                        status.text = "Hardware decoding ${if (hwDecoding) "on" else "off"}"
                    }
                    2 -> {
                        autoPlay = !autoPlay
                        prefs.edit().putBoolean("autoplay", autoPlay).apply()
                        status.text = "Auto-play ${if (autoPlay) "on" else "off"}"
                    }
                    3 -> pickRetries()
                    4 -> {
                        keepScreenOn = !keepScreenOn
                        prefs.edit().putBoolean("keep_screen", keepScreenOn).apply()
                        applyKeepScreen()
                        status.text = "Keep screen on ${if (keepScreenOn) "enabled" else "disabled"}"
                    }
                    5 -> {
                        showDebug = !showDebug
                        debugHandler.removeCallbacks(debugTick)
                        updateDebug()
                        if (showDebug) debugHandler.post(debugTick)
                        status.text = "Debug overlay ${if (showDebug) "on" else "off"}"
                    }
                    6 -> setOrChangePin()
                    7 -> {
                        val on = !prefs.getBoolean("pin_paid", true)
                        prefs.edit().putBoolean("pin_paid", on).apply()
                        status.text = "Paid channel PIN ${if (on) "on" else "off"}"
                    }
                    8 -> {
                        val on = !prefs.getBoolean("data_saver", false)
                        prefs.edit().putBoolean("data_saver", on).apply()
                        status.text = "Data saver ${if (on) "on" else "off"}"
                    }
                    9 -> pickBuffer()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun pickBuffer() {
        val values = arrayOf(500, 1000, 2000, 4000)
        val labels = values.map { "$it ms" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Network buffer")
            .setItems(labels) { _, index ->
                bufferMs = values[index]
                prefs.edit().putInt("buffer2", bufferMs).apply()
                status.text = "Buffer set to $bufferMs ms - restarting player"
                recreatePlayer()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickRetries() {
        val values = arrayOf(0, 1, 3, 5)
        val labels = arrayOf("Off", "1 attempt", "3 attempts", "5 attempts")
        AlertDialog.Builder(this)
            .setTitle("Reconnect attempts")
            .setItems(labels) { _, index ->
                maxRetries = values[index]
                prefs.edit().putInt("retries", maxRetries).apply()
                status.text = "Reconnect attempts: $maxRetries"
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun prefValue(key: String, def: Int): Int = prefs.getInt(key, def)

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == chatRequest && resultCode == Activity.RESULT_OK && data != null) {
            when (data.getStringExtra("cmd")) {
                "PAUSE" -> { mediaPlayer.pause(); playPauseButton.text = "Play" }
                "RESUME" -> { mediaPlayer.play(); playPauseButton.text = "Pause" }
                "STOP" -> { mediaPlayer.stop(); playPauseButton.text = "Play" }
            }
            val url = data.getStringExtra("url")
            if (!url.isNullOrBlank()) {
                playStream(url, false, data.getStringExtra("name"), data.getStringExtra("ref"), data.getStringExtra("ua"))
            }
        }
    }

    // ---------- Fullscreen ----------
    private fun setFullscreen(on: Boolean) {
        isFullscreen = on
        if (on) {
            chatContainer.visibility = View.GONE
            controlsBar.visibility = View.GONE
            tabBar.visibility = View.GONE
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                window.insetsController?.let {
                    it.hide(WindowInsets.Type.systemBars())
                    it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = (
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        or View.SYSTEM_UI_FLAG_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    )
            }
        } else {
            if (!isChatHidden) chatContainer.visibility = View.VISIBLE
            controlsBar.visibility = View.VISIBLE
            tabBar.visibility = View.VISIBLE
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                window.insetsController?.show(WindowInsets.Type.systemBars())
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
            }
        }
    }

    override fun onBackPressed() {
        if (isFullscreen) setFullscreen(false) else super.onBackPressed()
    }

    // ---------- Channels ----------
    private fun showChannels() {
        val code = prefs.getString("country", "in") ?: "in"
        val name = prefs.getString("country_name", "India") ?: "India"
        loadCountryPlaylist(code, name)
    }

    private fun loadCountryPlaylist(code: String, name: String) {
        prefs.edit().putString("country", code).putString("country_name", name).apply()
        loadPlaylist("countries/$code", "$name Channels")
    }

    private fun loadPlaylist(path: String, title: String) {
        status.text = "Loading $title..."
        executor.execute {
            try {
                val list = dropDead(Playlists.load(applicationContext, path))
                mainHandler.post {
                    if (list.isEmpty()) status.text = "No channels in this list right now. Try another country, or Free-TV curated."
                    else { status.text = "${list.size} channels loaded"; openChannelDialog(list, title) }
                }
            } catch (e: Exception) {
                mainHandler.post { status.text = "Could not load channels: ${e.message}" }
            }
        }
    }

    private fun dropDead(list: List<Channel>): List<Channel> {
        val ts = prefs.getLong("dead_ts", 0L)
        if (System.currentTimeMillis() - ts > 24 * 60 * 60 * 1000L) {
            prefs.edit().remove("dead_urls").apply()
            return list
        }
        val dead = prefs.getStringSet("dead_urls", emptySet()) ?: emptySet()
        return if (dead.isEmpty()) list else list.filter { it.url !in dead }
    }

    private fun removeDead(list: List<Channel>, title: String) {
        status.text = "Testing ${list.size} channels..."
        Thread {
            val alive = Playlists.probe(list) { d, t ->
                if (d % 10 == 0 || d == t) mainHandler.post { status.text = "Testing channels $d/$t" }
            }
            val aliveUrls = alive.map { it.url }.toSet()
            val deadNow = list.map { it.url }.filter { it !in aliveUrls }
            val all = (prefs.getStringSet("dead_urls", emptySet()) ?: emptySet()) + deadNow
            prefs.edit().putStringSet("dead_urls", all).putLong("dead_ts", System.currentTimeMillis()).apply()
            mainHandler.post {
                status.text = "${alive.size} working, ${deadNow.size} dead channels removed"
                if (alive.isNotEmpty()) openChannelDialog(alive, title)
            }
        }.start()
    }

    private val freeGroups = listOf(
        "DD Free Dish channels" to "",
        "All free Indian channels" to "countries/in",
        "Tamil Nadu channels" to "subdivisions/in-tn",
        "Tamil channels" to "languages/tam",
        "Hindi channels" to "languages/hin",
        "Telugu channels" to "languages/tel",
        "Malayalam channels" to "languages/mal",
        "Kannada channels" to "languages/kan"
    )


    private fun showKidsYouTube() {
        val channels = listOf(
            "Cartoon Network India" to "https://www.youtube.com/@CartoonNetworkIndia",
            "Discovery Kids India" to "https://www.youtube.com/@DiscoveryKidsIndia",
            "Green Gold TV" to "https://www.youtube.com/@GreenGoldTV",
            "Disney India" to "https://www.youtube.com/@DisneyIndia",
            "Peppa Pig" to "https://www.youtube.com/@OfficialPeppaPig",
            "Bluey" to "https://www.youtube.com/@officialblueytv",
            "CoComelon" to "https://www.youtube.com/@CoComelon",
            "Masha and the Bear" to "https://www.youtube.com/@MashaAndTheBear"
        )
        AlertDialog.Builder(this)
            .setTitle("Kids on YouTube")
            .setMessage("Opens in the YouTube app. Free clips and full episodes only, not live TV.")
            .setItems(channels.map { it.first }.toTypedArray()) { _, i ->
                val (label, link) = channels[i]
                try {
                    startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link)))
                    status.text = "Opening $label on YouTube"
                } catch (e: Exception) {
                    status.text = "Could not open YouTube: ${e.message}"
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun healthReportFor(path: String, label: String) {
        status.text = "Checking $label streams..."
        executor.execute {
            try {
                val list = Playlists.load(applicationContext, path)
                if (list.isEmpty()) {
                    mainHandler.post { status.text = "$label: no channels listed" }
                    return@execute
                }
                val alive = Playlists.probe(list) { done, total ->
                    if (done % 25 == 0 || done == total) mainHandler.post {
                        status.text = "Checking $label $done/$total"
                    }
                }
                mainHandler.post {
                    val dead = list.size - alive.size
                    val pct = if (list.isEmpty()) 0 else alive.size * 100 / list.size
                    AlertDialog.Builder(this)
                        .setTitle("Stream health - $label")
                        .setMessage("Channels: ${list.size}\nWorking: ${alive.size}\nNot responding: $dead\nHealth: $pct%")
                        .setPositiveButton("Close", null)
                        .show()
                    status.text = "$label health: $pct%"
                }
            } catch (e: Exception) {
                mainHandler.post { status.text = "Health check failed: ${e.message}" }
            }
        }
    }

    private fun showDthPicker() {
        val labels = freeGroups.map { it.first } + listOf(
            "Kids channels (free only)", "Paid kids channels (Tata Play)", "Kids on YouTube", "Stream health report")
        AlertDialog.Builder(this)
            .setTitle("Free Indian TV")
            .setItems(labels.toTypedArray()) { _, index ->
                when (index) {
                    freeGroups.size -> loadKidsFree()
                    freeGroups.size + 1 -> showPaidKids()
                    freeGroups.size + 2 -> showKidsYouTube()
                    freeGroups.size + 3 -> healthReportFor("countries/in", "India")
                    else -> {
                        val (label, path) = freeGroups[index]
                        if (index == 0) loadFreeDish() else loadPlaylist(path, label)
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openTataPlay() {
        val app = packageManager.getLaunchIntentForPackage("com.ryzmedia.tatasky")
        if (app != null) {
            startActivity(app)
        } else {
            startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("https://www.tataplay.com/dth/explore/watch-tata-play-on-mobile-app")))
        }
    }

    private fun showPaidKids() {
        if (prefs.getBoolean("pin_paid", true) && hasPin()) {
            promptPin("Enter your PIN to open paid channels") { showPaidKidsUnlocked() }
            return
        }
        showPaidKidsUnlocked()
    }

    private fun showPaidKidsUnlocked() {
        val paid = listOf(
            "Disney Channel - 658", "Disney Channel HD - 657", "Disney Junior - 686",
            "Super Hungama - 655", "Hungama - 652", "Cartoon Network - 667",
            "Pogo - 670", "Nick - 663", "Sonic - 674", "Discovery Kids - 672",
            "ETV Bal Bharat - 680", "Chutti TV - 693")
        AlertDialog.Builder(this)
            .setTitle("Paid kids channels")
            .setMessage("These need a Tata Play subscription. Pick one to open the Tata Play app and watch there.")
            .setItems(paid.toTypedArray()) { _, i ->
                status.text = "${paid[i].substringBefore(" - ")}: open Tata Play and tune to ${paid[i].substringAfter(" - ")}"
                openTataPlay()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private val rawIp = Regex("://\\d+\\.\\d+\\.\\d+\\.\\d+")
    private val paidKids = listOf("disney", "nick", "cartoon network", "pogo", "hungama",
        "sony yay", "discovery kids", "chutti", "kochu", "kushi", "etv bal bharat", "jiocinema")

    private fun loadKidsFree() {
        status.text = "Loading free kids channels..."
        Thread {
            try {
                val all = Playlists.load(applicationContext, "categories/kids")
                val extras = listOf(
                    Channel("3ABN Kids", "https://3abn.bozztv.com/3abn2/Kids_live/smil:Kids_live.smil/playlist.m3u8", "Kids", null, null),
                    Channel("Epic Kids Digital", "https://cc-t8lqe1o99pszu.akamaized.net/v1/master/3722c60a815c199d9c0ef36c5b73da68a62b09d1/cc-t8lqe1o99pszu/playlist.m3u8", "Kids", null, null)
                )
                val seen = mutableSetOf<String>()
                val free = (extras + all).filter { ch ->
                    val name = ch.name.lowercase()
                    !rawIp.containsMatchIn(ch.url) &&
                        paidKids.none { name.contains(it) } &&
                        ch.url.startsWith("http", true) &&
                        !ch.url.contains("youtube", true) &&
                        !ch.url.contains("jiocinema", true) && seen.add(ch.url)
                }
                mainHandler.post {
                    status.text = "${free.size} free kids channels (paid restreams hidden)"
                    if (free.isEmpty()) status.text = "No free kids channels found"
                    else openChannelDialog(free, "Kids - free channels")
                }
            } catch (e: Exception) {
                mainHandler.post { status.text = "Could not load kids list: ${e.message}" }
            }
        }.start()
    }

    private fun loadFreeDish() {
        status.text = "Loading DD Free Dish channels..."
        Thread {
            val online = runCatching { Playlists.load(applicationContext, "countries/in") }
            fun key(name: String) = name.substringBefore("(").substringBefore("[")
                .lowercase().filter { it.isLetterOrDigit() }
            val extras = runCatching { Playlists.loadExtras(applicationContext) }.getOrDefault(emptyList())
            val byName = (online.getOrDefault(emptyList()) + extras).distinctBy { it.url }.groupBy { key(it.name) }
            val lineup = "1|DD News;2|DD National;3|DD Kisan;6|Sun Marathi;8|DD Girnar;9|B4U Music;12|B4U Movies;16|Aaj Tak;21|DD Tamil;22|DD Punjabi;23|DD Sahyadri;25|Star Utsav;26|Sansad TV 1;27|Sansad TV 2;30|Bhojpuri Cinema;39|Sony Pal;54|Sanskar TV;59|PTC Punjabi;60|DD India;73|DD Sports;74|DD Bharati;79|DD Sports;86|DD Chandana;89|DD Malayalam;90|DD Assam;93|DD Bangla;115|TV9 Telugu;134|DD News HD;135|DD India HD;136|DD National HD;137|DD Sports HD;139|Sansad TV 1 HD;140|Sansad TV 2 HD;142|DD Tamil HD;147|Public TV;148|TV9 Marathi"
                .split(';').map { it.substringBefore('|') to it.substringAfter('|') }
            val candidates = lineup.map { (_, name) -> byName[key(name)].orEmpty() }
            mainHandler.post { status.text = "Searching backup sources and checking streams..." }
            val toCheck = candidates.flatten().distinctBy { it.url }
            val alive = Playlists.probe(toCheck) { d, t ->
                if (d % 5 == 0 || d == t) mainHandler.post { status.text = "Checking streams $d/$t" }
            }.map { it.url }.toSet()
            val matches = candidates.map { list -> list.filter { it.url in alive } }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                val labels = lineup.mapIndexed { i, (number, name) ->
                    val mark = when {
                        matches[i].isNotEmpty() -> "Working"
                        candidates[i].isNotEmpty() -> "Offline"
                        else -> "No stream found"
                    }
                    "$number · $name — $mark"
                }.toTypedArray()
                val working = matches.count { it.isNotEmpty() }
                status.text = if (online.isFailure) "Online playlist unavailable" else "$working of ${lineup.size} channels have a working stream"
                AlertDialog.Builder(this).setTitle("DD Free Dish · $working working")
                    .setItems(labels) { _, i ->
                        val sources = matches[i]
                        if (sources.isEmpty()) {
                            status.text = "No working stream for ${lineup[i].second}"
                        } else {
                            currentPlaylist = sources
                            currentIndex = 0
                            playChannel(sources.first())
                        }
                    }.setNegativeButton("Close", null).show()
            }
        }.start()
    }

    private var availableLangs: Set<String>? = null

    private fun showLanguagePicker() {
        ensureLanguages {
            val shown = languageList.filter { availableLangs == null || it.second in availableLangs!! }
            if (shown.isEmpty()) {
                status.text = "No language playlists available right now"
                return@ensureLanguages
            }
            AlertDialog.Builder(this).setTitle("Choose a language (${shown.size})")
                .setItems(shown.map { it.first }.toTypedArray()) { _, k ->
                    val (label, code) = shown[k]
                    loadPlaylist("languages/$code", "$label channels")
                }.setNegativeButton("Cancel", null).show()
        }
    }

    private fun ensureLanguages(onReady: () -> Unit) {
        availableLangs?.let { onReady(); return }
        val saved = prefs.getStringSet("lang_codes", null)
        if (!saved.isNullOrEmpty()) { availableLangs = saved; onReady(); return }
        status.text = "Checking available languages..."
        executor.execute {
            val codes = try {
                val text = java.net.URL("https://iptv-org.github.io/iptv/index.language.m3u")
                    .openStream().bufferedReader().readText()
                val byCode = Regex("tvg-code=\"([a-z]{3})\"").findAll(text).map { it.groupValues[1] }.toSet()
                if (byCode.isNotEmpty()) byCode else
                    Regex("group-title=\"([^\"]+)\"").findAll(text)
                        .map { it.groupValues[1].lowercase().take(3) }.toSet()
            } catch (e: Exception) {
                languageList.map { it.second }.toSet()
            }
            availableLangs = codes
            prefs.edit().putStringSet("lang_codes", codes).apply()
            mainHandler.post { status.text = ""; onReady() }
        }
    }

    private val languageList = listOf(
        "English" to "eng", "Hindi" to "hin", "Tamil" to "tam", "Telugu" to "tel", "Malayalam" to "mal",
        "Kannada" to "kan", "Bengali" to "ben", "Marathi" to "mar", "Gujarati" to "guj", "Punjabi" to "pan",
        "Odia" to "ori", "Bhojpuri" to "bho", "Urdu" to "urd", "Assamese" to "asm",
        "Arabic" to "ara", "Spanish" to "spa", "French" to "fra", "German" to "deu", "Portuguese" to "por",
        "Russian" to "rus", "Chinese" to "zho", "Japanese" to "jpn", "Korean" to "kor", "Turkish" to "tur",
        "Indonesian" to "ind", "Italian" to "ita"
    )

    private fun loadFromUrl(key: String, url: String, title: String) {
        status.text = "Loading $title..."
        Thread {
            try {
                val list = dropDead(Playlists.loadFrom(applicationContext, key, url).filter {
                    it.url.startsWith("http", true) && !it.url.contains("youtube.com", true) && !it.url.contains("youtu.be", true)
                })
                mainHandler.post {
                    if (list.isEmpty()) status.text = "No playable channels in $title" else openChannelDialog(list, title)
                }
            } catch (e: Exception) {
                mainHandler.post { status.text = "Could not load $title: ${e.message}" }
            }
        }.start()
    }

    private fun customEntries(): List<Pair<String, String>> =
        ((prefs.getStringSet("custom_playlists", emptySet()) ?: emptySet()).toList()).map {
            val name = if (it.contains("||")) it.substringBefore("||") else ""
            val url = if (it.contains("||")) it.substringAfter("||") else it
            (name.ifBlank { url.substringAfter("://").take(24) }) to url
        }

    private fun saveCustom(list: List<Pair<String, String>>) {
        prefs.edit().putStringSet("custom_playlists", list.map { "${it.first}||${it.second}" }.toSet()).apply()
    }

    private fun addCustomPlaylist() {
        val name = EditText(this).apply { hint = "Name (optional), e.g. Nexonic"; setSingleLine() }
        val url = EditText(this).apply { hint = "https://example.com/playlist.m3u"; setSingleLine() }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
            addView(name)
            addView(url)
        }
        AlertDialog.Builder(this)
            .setTitle("Add an M3U link")
            .setMessage("Only add playlists of channels that are free to watch where you live.")
            .setView(box)
            .setPositiveButton("Add") { _, _ ->
                val link = url.text.toString().trim()
                if (link.startsWith("http", true)) {
                    val label = name.text.toString().trim().ifBlank { link.substringAfter("://").take(24) }
                    saveCustom(customEntries() + (label to link))
                    loadFromUrl("c_" + link.hashCode(), link, label)
                } else status.text = "That is not a web link"
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun manageCustomPlaylists() {
        val list = customEntries()
        if (list.isEmpty()) {
            status.text = "No saved links yet"
            return
        }
        val checked = BooleanArray(list.size)
        AlertDialog.Builder(this)
            .setTitle("Tick links to delete")
            .setMultiChoiceItems(list.map { it.first }.toTypedArray(), checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("Delete") { _, _ ->
                val keep = list.filterIndexed { index, _ -> !checked[index] }
                saveCustom(keep)
                status.text = if (keep.size == list.size) "Nothing deleted" else "Removed ${list.size - keep.size} link(s)"
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAllMenu() {
        val custom = customEntries()
        val items = mutableListOf(
            "All channels worldwide", "By country", "By genre", "By language",
            "Free-TV curated (free channels only)", "TV guide (India, now and next)", "Add an M3U link...",
            if (isRec) "Stop recording" else "Record this channel", "My recordings"
        )
        custom.forEach { items.add(it.first) }
        if (custom.isNotEmpty()) items.add("Manage my links...")
        AlertDialog.Builder(this)
            .setTitle("Browse everything")
            .setItems(items.toTypedArray()) { _, i ->
                when {
                    i == 0 -> loadPlaylist("index", "All channels")
                    i == 1 -> showCountryPicker()
                    i == 2 -> showGenrePicker()
                    i == 3 -> showLanguagePicker()
                    i == 4 -> loadFromUrl("x_freetv_main", "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8", "Free-TV curated")
                    i == 5 -> showTvGuide()
                    i == 6 -> addCustomPlaylist()
                    i == 7 -> toggleRecording()
                    i == 8 -> showRecordings()
                    i == items.lastIndex && custom.isNotEmpty() -> manageCustomPlaylists()
                    else -> custom[i - 9].let { (label, link) -> loadFromUrl("c_" + link.hashCode(), link, label) }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }


    private var homeChannels: List<Channel> = emptyList()
    private var homeAdapter: ChannelTileAdapter? = null



    private fun liveContext(): String {
        val name = prefs.getString("last_name", null) ?: "nothing"
        val state = when {
            mediaPlayer.isPlaying -> "playing"
            else -> "not playing"
        }
        val net = when {
            !isOnline() -> "offline"
            isMobileData() -> "mobile data"
            else -> "Wi-Fi"
        }
        return "Channel: $name\nState: $state\nNetwork: $net\n" +
            "Channels in current list: ${currentPlaylist.size}\n" +
            "Last player message: ${status.text}"
    }


    private fun checkForUpdates(silent: Boolean) {
        Thread {
            val update = UpdateChecker.check(applicationContext) ?: run {
                if (!silent) runOnUiThread { status.text = "You are on the latest version." }
                return@Thread
            }
            runOnUiThread { showUpdateDialog(update) }
        }.start()
    }

    private fun showUpdateDialog(update: UpdateChecker.Update) {
        AlertDialog.Builder(this)
            .setTitle("Update available - ${update.versionName}")
            .setMessage(update.notes.ifBlank { "A newer version of AI VLC is ready." })
            .setPositiveButton("Download and install") { _, _ -> downloadUpdate(update) }
            .setNegativeButton("Later", null)
            .show()
    }

    private fun downloadUpdate(update: UpdateChecker.Update) {
        if (!UpdateChecker.canInstallPackages(this)) {
            Toast.makeText(this, "Allow installs from AI VLC, then tap update again.", Toast.LENGTH_LONG).show()
            UpdateChecker.requestInstallPermission(this)
            return
        }
        status.text = "Downloading update 0%"
        Thread {
            val apk = UpdateChecker.download(applicationContext, update) { pct ->
                runOnUiThread { status.text = "Downloading update $pct%" }
            }
            runOnUiThread {
                if (apk != null) {
                    status.text = "Opening installer..."
                    UpdateChecker.install(this, apk)
                } else {
                    status.text = "Update failed: download or signature mismatch."
                }
            }
        }.start()
    }


    // ---------- Recording ----------
    private var isRec = false

    private fun recordingsDir(): java.io.File =
        java.io.File(getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES) ?: filesDir, "AIVLC").apply { mkdirs() }

    private fun toggleRecording(): String {
        if (isRec) {
            mediaPlayer.record(null)
            isRec = false
            status.text = "Recording stopped. Open Browse > My recordings."
            return "Recording stopped."
        }
        if (!mediaPlayer.isPlaying) {
            status.text = "Start a channel first, then record"
            return "Nothing is playing, so there is nothing to record."
        }
        val ok = mediaPlayer.record(recordingsDir().absolutePath)
        isRec = ok
        status.text = if (ok) "Recording ${prefs.getString("last_name", "")}..." else "Recording is not possible on this stream"
        return if (ok) "Recording started." else "This stream cannot be recorded."
    }

    private fun showRecordings() {
        val files = recordingsDir().listFiles()?.filter { it.isFile && it.length() > 0 }?.sortedByDescending { it.lastModified() } ?: emptyList()
        if (files.isEmpty()) { status.text = "No recordings yet"; return }
        val labels = files.map { "${it.name}  (${it.length() / 1_048_576} MB)" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("My recordings")
            .setItems(labels) { _, i -> recordingActions(files[i]) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun recordingActions(f: java.io.File) {
        AlertDialog.Builder(this)
            .setTitle(f.name)
            .setItems(arrayOf("Play", "Share / save a copy", "Delete")) { _, i ->
                when (i) {
                    0 -> playStream(android.net.Uri.fromFile(f).toString(), false, f.nameWithoutExtension)
                    1 -> {
                        val uri = androidx.core.content.FileProvider.getUriForFile(this, "${packageName}.fileprovider", f)
                        startActivity(android.content.Intent.createChooser(
                            android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "video/*"
                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }, "Save or share recording"))
                    }
                    else -> { f.delete(); status.text = "Recording deleted" }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun wireAudioService() {

        AudioService.onPlay = { runOnUiThread { if (!mediaPlayer.isPlaying) mediaPlayer.play() } }
        AudioService.onPause = { runOnUiThread { if (mediaPlayer.isPlaying) mediaPlayer.pause() } }
        AudioService.onNext = { runOnUiThread { switchChannel(1) } }
        AudioService.onPrev = { runOnUiThread { switchChannel(-1) } }
        AudioService.onStop = { runOnUiThread { mediaPlayer.stop() } }
    }

    private fun setupDashboard() {
        val grid = findViewById<android.widget.GridView>(R.id.homeGrid)
        val chips = findViewById<android.widget.LinearLayout>(R.id.chipsRow)
        val search = findViewById<EditText>(R.id.homeSearch)
        val adapter = ChannelTileAdapter(this, emptyList(), { channel ->
            playChannel(channel)
        }, { channel ->
            val added = toggleFavorite(channel)
            Toast.makeText(this, if (added) "${channel.name} added to My List" else "${channel.name} removed", Toast.LENGTH_SHORT).show()
        })
        val widthDp = resources.configuration.screenWidthDp
        grid.numColumns = if (widthDp >= 600) 4 else if (widthDp >= 480) 3 else 2
        homeAdapter = adapter
        grid.adapter = adapter

        val groups = listOf(
            "All" to "countries/in",
            "Tamil" to "languages/tam",
            "Hindi" to "languages/hin",
            "Kids" to "categories/kids",
            "News" to "categories/news",
            "Sports" to "categories/sports",
            "Movies" to "categories/movies"
        )
        for ((label, path) in groups) {
            val chip = Button(this, null, 0, R.style.PlayerButton)
            chip.text = label
            chip.textSize = 12f
            val params = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.marginEnd = (6 * resources.displayMetrics.density).toInt()
            chip.layoutParams = params
            chip.setOnClickListener {
                status.text = "Loading $label..."
                executor.execute {
                    try {
                        val list = Playlists.load(applicationContext, path)
                        mainHandler.post {
                            homeChannels = list
                            adapter.submit(list)
                            pickFeatured(list)
                            status.text = "$label: ${list.size} channels"
                        }
                    } catch (e: Exception) {
                        mainHandler.post { status.text = "Could not load $label: ${e.message}" }
                    }
                }
            }
            chips.addView(chip)
        }

        search.doAfterTextChanged { text ->
            val term = text?.toString()?.trim().orEmpty()
            val filtered = if (term.isEmpty()) homeChannels
            else homeChannels.filter { it.name.contains(term, true) }.take(150)
            adapter.submit(filtered)
        }

        renderRecent()

        status.text = "Loading channels..."
        executor.execute {
            try {
                val list = Playlists.load(applicationContext, "countries/in")
                mainHandler.post {
                    homeChannels = list
                    adapter.submit(list)
                    pickFeatured(list)
                    status.text = "${list.size} channels ready"
                }
            } catch (e: Exception) {
                mainHandler.post { status.text = "Could not load channels: ${e.message}" }
            }
        }
    }


    private fun recordRecent(name: String, url: String) {
        val lines = prefs.getString("recents", "")?.split("\n")?.filter { it.isNotBlank() }?.toMutableList()
            ?: mutableListOf()
        lines.removeAll { it.endsWith("|$url") }
        lines.add("$name|$url")
        while (lines.size > 8) lines.removeAt(0)
        prefs.edit().putString("recents", lines.joinToString("\n")).apply()
    }

    private fun renderRecent() {
        val row = findViewById<android.widget.LinearLayout>(R.id.recentRow)
        val title = findViewById<View>(R.id.recentTitle)
        val scroll = findViewById<View>(R.id.recentScroll)
        row.removeAllViews()
        val lines = prefs.getString("recents", "")?.split("\n")?.filter { it.contains("|") } ?: emptyList()
        if (lines.isEmpty()) { title.visibility = View.GONE; scroll.visibility = View.GONE; return }
        title.visibility = View.VISIBLE
        scroll.visibility = View.VISIBLE
        for (line in lines.reversed()) {
            val name = line.substringBefore("|")
            val url = line.substringAfter("|")
            val chip = Button(this, null, 0, R.style.PlayerButton)
            chip.text = name
            chip.textSize = 11f
            chip.maxLines = 1
            val params = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.marginEnd = (6 * resources.displayMetrics.density).toInt()
            chip.layoutParams = params
            chip.setOnClickListener {
                playStream(url, false, name, null, null)
            }
            row.addView(chip)
        }
    }


    private var featuredChannel: Channel? = null

    private fun paletteFor(name: String): IntArray {
        val palettes = arrayOf(
            intArrayOf(0xFF17324A.toInt(), 0xFF0E2436.toInt()),
            intArrayOf(0xFF2A1B3D.toInt(), 0xFF1A1026.toInt()),
            intArrayOf(0xFF10352C.toInt(), 0xFF0A241E.toInt()),
            intArrayOf(0xFF3A2418.toInt(), 0xFF241609.toInt()),
            intArrayOf(0xFF1B2C42.toInt(), 0xFF101C2C.toInt())
        )
        val index = (name.hashCode() and 0x7fffffff) % palettes.size
        return palettes[index]
    }

    private fun showFeatured(channel: Channel) {
        featuredChannel = channel
        val card = findViewById<View>(R.id.featuredCard)
        val logo = findViewById<android.widget.ImageView>(R.id.featuredLogo)
        val name = findViewById<android.widget.TextView>(R.id.featuredName)
        val sub = findViewById<android.widget.TextView>(R.id.featuredSub)
        val play = findViewById<View>(R.id.featuredPlay)

        name.text = channel.name
        sub.text = if (channel.group.isNotBlank()) channel.group else "Live now"
        loadFeaturedProgramme(channel)
        val colors = paletteFor(channel.name)
        val bg = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, colors)
        bg.cornerRadius = (14 * resources.displayMetrics.density)
        card.background = bg

        logo.setImageDrawable(null)
        val url = channel.logo
        if (prefs.getBoolean("data_saver", false) && isMobileData()) {
            logo.visibility = View.GONE
        } else if (url.isNullOrBlank()) {
            logo.visibility = View.GONE
        } else {
            logo.visibility = View.VISIBLE
            executor.execute {
                try {
                    val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                    conn.connectTimeout = 6000
                    conn.readTimeout = 6000
                    conn.setRequestProperty("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
                    val bytes = conn.inputStream.use { it.readBytes() }
                    conn.disconnect()
                    val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bmp != null) mainHandler.post { logo.setImageBitmap(bmp) }
                } catch (e: Exception) { }
            }
        }

        val action = View.OnClickListener { featuredChannel?.let { playChannel(it) } }
        card.setOnClickListener(action)
        play.setOnClickListener(action)
    }


    private fun loadFeaturedProgramme(channel: Channel) {
        executor.execute {
            try {
                val now = System.currentTimeMillis()
                val hit = Epg.indiaGuide(applicationContext).firstOrNull {
                    it.start <= now && it.end > now &&
                        (it.channelId == channel.id || it.channelName.equals(channel.name, true))
                } ?: return@execute
                mainHandler.post {
                    if (featuredChannel?.url != channel.url) return@post
                    findViewById<android.widget.TextView>(R.id.featuredSub).text =
                        "NOW ${hit.timeRange()}  ${hit.title}"
                }
            } catch (e: Exception) { }
        }
    }

    private fun pickFeatured(list: List<Channel>) {
        if (featuredChannel != null) return
        val choice = list.firstOrNull { !it.logo.isNullOrBlank() } ?: list.firstOrNull() ?: return
        showFeatured(choice)
    }

    private fun showDashboard(show: Boolean) {
        val dash = findViewById<View>(R.id.dashboard)
        dash.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun showTvGuide() {
        status.text = "Loading TV guide..."
        executor.execute {
            try {
                val now = System.currentTimeMillis()
                val soon = now + 3 * 60 * 60 * 1000L
                val current = Epg.indiaGuide(applicationContext)
                    .filter { it.end > now && it.start < soon }
                    .sortedWith(compareBy({ it.channelName.lowercase() }, { it.start }))
                mainHandler.post {
                    if (current.isEmpty()) {
                        status.text = "Guide has no programmes for the next 3 hours"
                        return@post
                    }
                    val shown = current.take(400)
                    val lines = shown.map { "${it.channelName}\n${it.timeRange()}  ${it.title}" }
                    status.text = "${current.size} programmes in the next 3 hours"
                    AlertDialog.Builder(this)
                        .setTitle("TV guide - India")
                        .setItems(lines.toTypedArray()) { _, k ->
                            val prog = shown[k]
                            val match = currentPlaylist?.firstOrNull {
                                it.name.equals(prog.channelName, true) || it.name.contains(prog.channelName, true)
                            }
                            if (match == null) {
                                status.text = "${prog.channelName}: open that channel's list first"
                            } else if (match.catchupSource != null && match.catchupDays > 0) {
                                val link = Epg.catchupUrl(match.catchupSource, prog.start, prog.end)
                                playChannel(match.copy(url = link))
                                status.text = "Catch-up: ${prog.title}"
                            } else {
                                playChannel(match)
                                status.text = "Live: ${match.name} (no catch-up for this channel)"
                            }
                        }
                        .setNegativeButton("Close", null)
                        .show()
                }
            } catch (e: Exception) {
                mainHandler.post { status.text = "Guide unavailable: ${e.message}" }
            }
        }
    }

    private fun showGenrePicker() {
        val names = Playlists.genres.map { it.first }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Choose a genre")
            .setItems(names) { _, index ->
                val (label, slug) = Playlists.genres[index]
                loadPlaylist("categories/$slug", label)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCountryPicker() {
        val names = countries.map { it.first }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Choose a country")
            .setItems(names) { _, index ->
                val (name, code) = countries[index]
                loadCountryPlaylist(code, name)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun switchChannel(direction: Int) {
        if (currentPlaylist.isEmpty()) {
            status.text = "Open Channels or Country first to switch"
            return
        }
        if (currentIndex < 0) currentIndex = 0
        currentIndex = (currentIndex + direction + currentPlaylist.size) % currentPlaylist.size
        val channel = currentPlaylist[currentIndex]
        playChannel(channel)
    }

    private fun playChannel(c: Channel) {
        triedUrls.clear()
        triedUrls.add(c.url)
        playStream(c.url, false, c.name, c.referrer, c.userAgent)
    }

    private fun openChannelDialog(list: List<Channel>, title: String) {
        currentPlaylist = list
        currentIndex = -1
        status.text = "${list.size} channels - long-press to favorite"
        val view = layoutInflater.inflate(R.layout.dialog_channels, null)
        val search = view.findViewById<EditText>(R.id.searchInput)
        val listView = view.findViewById<ListView>(R.id.channelList)
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, list)
        listView.adapter = adapter

        val dialog = AlertDialog.Builder(this)
            .setTitle("$title (${list.size})")
            .setView(view)
            .setNeutralButton("Remove dead") { _, _ -> removeDead(list, title) }
            .setNegativeButton("Close", null)
            .create()

        listView.setOnItemClickListener { _, _, position, _ ->
            adapter.getItem(position)?.let {
                playChannel(it)
                dialog.dismiss()
            }
        }

        listView.setOnItemLongClickListener { _, _, position, _ ->
            adapter.getItem(position)?.let {
                val added = toggleFavorite(it)
                Toast.makeText(this, if (added) "Added to favorites" else "Removed from favorites", Toast.LENGTH_SHORT).show()
            }
            true
        }

        search.doAfterTextChanged { text -> adapter.filter.filter(text?.toString() ?: "") }
        dialog.show()
    }

    private fun showFavorites() {
        val favs = loadFavorites()
        if (favs.isEmpty()) {
            status.text = "No favorites yet. Long-press a channel to add one."
            return
        }
        openChannelDialog(favs, "Favorites")
    }

    private fun loadFavorites(): List<Channel> {
        val raw = prefs.getString("favorites", "[]") ?: "[]"
        val arr = JSONArray(raw)
        val result = mutableListOf<Channel>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            result.add(Channel(o.optString("name"), o.optString("url"), "", null, null, null, 0, o.optString("ref").ifEmpty { null }, o.optString("ua").ifEmpty { null }))
        }
        return result
    }

    private fun toggleFavorite(channel: Channel): Boolean {
        val favs = loadFavorites().toMutableList()
        val existing = favs.firstOrNull { it.url == channel.url }
        if (existing != null) {
            favs.remove(existing)
        } else {
            favs.add(channel)
        }
        val arr = JSONArray()
        favs.forEach {
            arr.put(JSONObject().put("name", it.name).put("url", it.url).put("ref", it.referrer ?: "").put("ua", it.userAgent ?: ""))
        }
        prefs.edit().putString("favorites", arr.toString()).apply()
        return existing == null
    }

    // ---------- Sleep timer ----------
    private fun showSleepTimer() {
        val options = arrayOf("Off", "15 minutes", "30 minutes", "60 minutes", "90 minutes")
        AlertDialog.Builder(this)
            .setTitle("Sleep timer")
            .setItems(options) { _, index ->
                setSleepTimer(when (index) {
                    1 -> 15
                    2 -> 30
                    3 -> 60
                    4 -> 90
                    else -> 0
                })
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun setSleepTimer(minutes: Int) {
        sleepRunnable?.let { sleepHandler.removeCallbacks(it) }
        if (minutes == 0) {
            status.text = "Sleep timer off"
            return
        }
        val r = Runnable {
            mediaPlayer.pause()
            playPauseButton.text = "Play"
            status.text = "Sleep timer ended - playback paused"
        }
        sleepRunnable = r
        sleepHandler.postDelayed(r, minutes * 60_000L)
        status.text = "Sleep timer set for $minutes minutes"
    }

    // ---------- Audio ----------
    private fun showAudioOptions() {
        val tracks = mediaPlayer.audioTracks
        if (tracks == null || tracks.isEmpty()) {
            status.text = "Start a stream first to see audio tracks"
            return
        }
        val names = tracks.map { it.name }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Audio")
            .setItems(names) { _, index ->
                mediaPlayer.setAudioTrack(tracks[index].id)
                status.text = "Audio: ${tracks[index].name}"
            }
            .setNeutralButton(if (isAudioOnly) "Show video" else "Audio only") { _, _ ->
                toggleAudioOnly()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun toggleAudioOnly() {
        if (!isAudioOnly) {
            mediaPlayer.setVideoTrack(-1)
            isAudioOnly = true
            status.text = "Audio only mode - video hidden"
        } else {
            val videos = mediaPlayer.videoTracks
            if (videos != null && videos.isNotEmpty()) mediaPlayer.setVideoTrack(videos[0].id)
            isAudioOnly = false
            status.text = "Video restored"
        }
    }

    // ---------- Subtitles (stream or file from phone) ----------
    private fun embeddedSubtitles() = mediaPlayer.spuTracks?.filter { it.id >= 0 } ?: emptyList()

    private val subtitlePicker = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) loadSubtitleFromPhone(uri) }

    private fun pickSubtitleFile() {
        subtitlePicker.launch(arrayOf("*/*"))
    }

    private fun loadSubtitleFromPhone(uri: android.net.Uri) {
        Thread {
            try {
                val rawName = contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
                } ?: "subtitle.srt"
                val ext = rawName.substringAfterLast('.', "srt").lowercase()
                if (ext !in setOf("srt", "vtt", "ass", "ssa", "sub")) {
                    runOnUiThread { status.text = "Unsupported file. Choose .srt, .vtt, .ass or .ssa" }
                    return@Thread
                }
                val dir = java.io.File(cacheDir, "subs").apply { mkdirs() }
                val out = java.io.File(dir, "ext_${System.currentTimeMillis()}.$ext")
                contentResolver.openInputStream(uri)?.use { input ->
                    out.outputStream().use { input.copyTo(it) }
                } ?: throw Exception("Cannot open file")
                runOnUiThread {
                    mediaPlayer.addSlave(
                        org.videolan.libvlc.interfaces.IMedia.Slave.Type.Subtitle,
                        android.net.Uri.fromFile(out), true
                    )
                    status.text = "Subtitle loaded: $rawName"
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Could not load subtitle: ${e.message}" }
            }
        }.start()
    }

    // ---------- Online subtitles (OpenSubtitles) ----------
    private fun showSubtitleOptions() {
        val tracks = embeddedSubtitles()
        val items = ArrayList<String>()
        items.add("Find subtitles online")
        items.add("Online subtitle account")
        tracks.forEach { items.add(it.name) }
        AlertDialog.Builder(this)
            .setTitle("Subtitles")
            .setItems(items.toTypedArray()) { _, index ->
                when (index) {
                    0 -> findSubtitlesOnline()
                    1 -> showSubtitleAccount()
                    else -> {
                        val t = tracks[index - 2]
                        mediaPlayer.setSpuTrack(t.id)
                        status.text = "Subtitles: ${t.name}"
                    }
                }
            }
            .setNeutralButton("Turn off") { _, _ ->
                mediaPlayer.setSpuTrack(-1)
                status.text = "Subtitles off"
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSubtitleAccount() {
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(48, 24, 48, 0)
        }
        fun field(hint: String, value: String, password: Boolean = false) = android.widget.EditText(this).apply {
            this.hint = hint
            setText(value)
            setSingleLine()
            if (password) inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            box.addView(this)
        }
        val key = field("OpenSubtitles API key", prefs.getString("os_key", "") ?: "")
        val user = field("OpenSubtitles username", prefs.getString("os_user", "") ?: "")
        val pass = field("OpenSubtitles password", prefs.getString("os_pass", "") ?: "", true)
        val lang = field("Subtitle language code (en, hi, ta)", prefs.getString("sub_lang", "en") ?: "en")
        AlertDialog.Builder(this)
            .setTitle("Online subtitle account")
            .setMessage("Free account and API key from opensubtitles.com. Stored only on this phone.")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                prefs.edit()
                    .putString("os_key", key.text.toString().trim())
                    .putString("os_user", user.text.toString().trim())
                    .putString("os_pass", pass.text.toString())
                    .putString("sub_lang", lang.text.toString().trim().ifBlank { "en" })
                    .apply()
                status.text = "Subtitle account saved"
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun findSubtitlesOnline() {
        val key = prefs.getString("os_key", "") ?: ""
        if (key.isBlank()) { showSubtitleAccount(); return }
        val field = android.widget.EditText(this).apply {
            setText(prefs.getString("last_name", "") ?: "")
            hint = "Movie or show title"
            setSingleLine()
        }
        AlertDialog.Builder(this)
            .setTitle("Search subtitles")
            .setView(field)
            .setPositiveButton("Search") { _, _ -> runSubtitleSearch(field.text.toString()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun runSubtitleSearch(query: String) {
        if (query.isBlank()) return
        val key = prefs.getString("os_key", "") ?: ""
        val lang = prefs.getString("sub_lang", "en") ?: "en"
        status.text = "Searching subtitles..."
        Thread {
            try {
                val results = SubtitleFinder.search(key, query, lang)
                runOnUiThread {
                    if (results.isEmpty()) { status.text = "No subtitles found for \"$query\""; return@runOnUiThread }
                    status.text = "${results.size} subtitles found"
                    AlertDialog.Builder(this)
                        .setTitle("Choose subtitle")
                        .setItems(results.map { "${it.title} (${it.language}, ${it.downloads} downloads)" }.toTypedArray()) { _, i ->
                            downloadOnlineSubtitle(results[i])
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Subtitle search failed: ${e.message}" }
            }
        }.start()
    }

    private fun downloadOnlineSubtitle(r: SubtitleFinder.Result) {
        val key = prefs.getString("os_key", "") ?: ""
        val user = prefs.getString("os_user", "") ?: ""
        val pass = prefs.getString("os_pass", "") ?: ""
        if (user.isBlank() || pass.isBlank()) { status.text = "Add your OpenSubtitles username and password first"; showSubtitleAccount(); return }
        status.text = "Downloading subtitle..."
        Thread {
            try {
                val file = SubtitleFinder.download(key, user, pass, r.fileId, java.io.File(cacheDir, "subs"))
                runOnUiThread {
                    mediaPlayer.addSlave(
                        org.videolan.libvlc.interfaces.IMedia.Slave.Type.Subtitle,
                        android.net.Uri.fromFile(file), true
                    )
                    status.text = "Subtitle loaded: ${r.title}"
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Subtitle download failed: ${e.message}" }
            }
        }.start()
    }

    private fun autoSelectSubtitle() {
        val tracks = embeddedSubtitles()
        if (tracks.isEmpty()) return
        val pick = tracks.firstOrNull { it.name.contains("eng", true) } ?: tracks.first()
        mediaPlayer.setSpuTrack(pick.id)
        status.text = "Subtitles on: ${pick.name}"
    }

    // ---------- Aspect ----------
    private fun cycleAspect() = setAspect((aspectIndex + 1) % 4)

    private fun playStream(url: String, isRetry: Boolean = false, name: String? = null, ref: String? = null, ua: String? = null) {
        isRec = false
        if (!isRetry) { retryCount = 0; lastRef = ref; lastUa = ua }
        playerState = "CONNECTING"
        showDashboard(false)
        if (!isRetry && !name.isNullOrBlank()) {
            recordRecent(name, url)
            AudioService.start(applicationContext, name, "AI VLC - live")
        }
        if (!isRetry && !name.isNullOrBlank()) currentPlaylist.firstOrNull { it.url == url }?.let { showFeatured(it) }
        updateDebug()
        lastUrl = url
        val found = currentPlaylist.indexOfFirst { it.url == url }
        if (found >= 0) currentIndex = found
        prefs.edit().putString("last_url", url).putString("last_name", name ?: prefs.getString("last_name", url))
            .putString("last_ref", lastRef).putString("last_ua", lastUa).apply()
        val media = Media(libVLC, android.net.Uri.parse(url))
        val attempt = if (isRetry) retryCount else 0
        media.setHWDecoderEnabled(if (attempt == 1) false else hwDecoding, false)
        media.addOption(":network-caching=${bufferMs + attempt * 1000}")
        lastRef?.let { media.addOption(":http-referrer=$it") }
        val browserUa = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
        (lastUa ?: if (attempt >= 2) browserUa else null)?.let { media.addOption(":http-user-agent=$it") }
        mediaPlayer.media = media
        media.release()
        mediaPlayer.play()
        playPauseButton.text = "Pause"
        status.text = "Playing: ${name ?: prefs.getString("last_name", url)}"
    }

    override fun onDestroy() {
        super.onDestroy()
        Bridge.action = null
        Bridge.play = null
        sleepRunnable?.let { sleepHandler.removeCallbacks(it) }
        debugHandler.removeCallbacks(debugTick)
        mediaPlayer.stop()
        mediaPlayer.detachViews()
        mediaPlayer.release()
        libVLC.release()
        executor.shutdown()
    }
    private val countries get() = Playlists.countries
}
