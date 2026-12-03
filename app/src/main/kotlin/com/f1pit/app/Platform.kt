package com.f1pit.app

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.f1pit.core.TelemetryStore
import com.google.ai.edge.litertlm.ActivationDataType
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.NoRepeatNgramConfig
import com.google.ai.edge.litertlm.RepetitionPenaltyConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.Locale

// ======================================================================================
// Network
// ======================================================================================

object Net {
    /**
     * IPv4 addresses of this phone, to type into the game's "UDP IP Address" setting.
     * Uses the system's link properties first (reliable on modern Android) and the raw
     * interface list as a fallback, and puts Wi-Fi / hotspot addresses first.
     */
    fun localIps(context: Context): List<String> {
        val found = LinkedHashSet<String>()
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            @Suppress("DEPRECATION")
            val nets = cm.allNetworks.toList()
            for (n in nets) {
                val lp = cm.getLinkProperties(n) ?: continue
                val name = lp.interfaceName.orEmpty()
                for (la in lp.linkAddresses) {
                    val a = la.address
                    if (a is Inet4Address && !a.isLoopbackAddress) found += (a.hostAddress ?: continue) + (if (name.isNotEmpty()) "  ($name)" else "")
                }
            }
        } catch (_: Exception) { }
        try {
            for (ni in NetworkInterface.getNetworkInterfaces().toList()) {
                if (!ni.isUp || ni.isLoopback) continue
                for (a in ni.inetAddresses.toList()) {
                    if (a is Inet4Address && !a.isLoopbackAddress) {
                        val h = a.hostAddress ?: continue
                        if (found.none { it.startsWith(h) }) found += "$h  (${ni.name})"
                    }
                }
            }
        } catch (_: Exception) { }
        // wlan / ap interfaces first, mobile data (rmnet) last: only a LAN address is useful for the game
        return found.sortedBy { s ->
            when {
                s.contains("wlan") || s.contains("ap") || s.contains("eth") -> 0
                s.contains("rmnet") || s.contains("ccmni") || s.contains("tun") -> 2
                else -> 1
            }
        }
    }

    fun bareIp(entry: String) = entry.substringBefore(' ')
}

/** Listens for the game's UDP telemetry and feeds every datagram into the store. */
class UdpReceiver(private val store: TelemetryStore, private val scope: CoroutineScope) {
    private var job: Job? = null
    private val _status = MutableStateFlow("Stopped")
    val status: StateFlow<String> = _status
    /** Address the game is sending from (shows the game is really reaching the phone). */
    val sender = MutableStateFlow("")
    val packets = MutableStateFlow(0L)

    fun start(port: Int) {
        stop()
        job = scope.launch(Dispatchers.IO) {
            try {
                DatagramSocket(null).use { s ->
                    s.reuseAddress = true
                    s.bind(InetSocketAddress(port))
                    s.soTimeout = 1000
                    s.receiveBufferSize = 1 shl 20
                    val buf = ByteArray(2048)
                    val pkt = DatagramPacket(buf, buf.size)
                    _status.value = "Listening on UDP port $port"
                    var n = 0L
                    while (isActive) {
                        try {
                            pkt.length = buf.size
                            s.receive(pkt)
                            store.ingest(buf, pkt.length)
                            n++
                            if (n % 60 == 1L) { sender.value = pkt.address?.hostAddress.orEmpty(); packets.value = n }
                        } catch (_: SocketTimeoutException) {
                            // no packet this second, keep waiting
                        }
                    }
                }
            } catch (e: Exception) {
                _status.value = "Socket error: ${e.message}"
            }
        }
    }

    fun stop() {
        job?.cancel(); job = null
        _status.value = "Stopped"
    }
}

/**
 * Receives tiny "TALK" datagrams from the companion script on the PC (a hotkey on the keyboard or
 * wheel) so the phone's microphone opens without touching it.
 */
class CommandListener(private val scope: CoroutineScope, private val onTalk: () -> Unit) {
    private var job: Job? = null
    val status = MutableStateFlow("")

    fun start(port: Int) {
        stop()
        job = scope.launch(Dispatchers.IO) {
            try {
                DatagramSocket(null).use { s ->
                    s.reuseAddress = true
                    s.bind(InetSocketAddress(port))
                    s.soTimeout = 1000
                    val buf = ByteArray(64)
                    val pkt = DatagramPacket(buf, buf.size)
                    status.value = "Listening for PC hotkey on UDP $port"
                    while (isActive) {
                        try {
                            pkt.length = buf.size
                            s.receive(pkt)
                            val msg = String(buf, 0, pkt.length, Charsets.US_ASCII).trim().uppercase()
                            if (msg.startsWith("TALK")) withContext(Dispatchers.Main) { onTalk() }
                        } catch (_: SocketTimeoutException) { }
                    }
                }
            } catch (e: Exception) { status.value = "PC hotkey socket error: ${e.message}" }
        }
    }

    fun stop() { job?.cancel(); job = null; status.value = "" }
}

// ======================================================================================
// Voice out (text to speech)
// ======================================================================================

/** Android text-to-speech for the engineer's radio calls (uses an offline voice when one exists). */
class Voice(context: Context, private val onSpeaking: (Boolean) -> Unit) {
    private var ready = false
    private lateinit var tts: TextToSpeech
    private val main = Handler(Looper.getMainLooper())
    private var pending = 0

    var rate = 1.12f
        set(v) { field = v; if (ready) tts.setSpeechRate(v) }

    init {
        tts = TextToSpeech(context) { code ->
            if (code == TextToSpeech.SUCCESS) {
                tts.language = Locale.UK
                tts.voices?.firstOrNull { it.locale.language == "en" && !it.isNetworkConnectionRequired }?.let { tts.voice = it }
                tts.setSpeechRate(rate)
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { main.post { onSpeaking(true) } }
                    override fun onDone(utteranceId: String?) { main.post { pending = (pending - 1).coerceAtLeast(0); if (pending == 0) onSpeaking(false) } }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { main.post { pending = (pending - 1).coerceAtLeast(0); if (pending == 0) onSpeaking(false) } }
                })
                ready = true
            }
        }
    }

    fun speak(text: String, urgent: Boolean) {
        if (!ready) return
        if (urgent) pending = 0
        pending++
        tts.speak(text, if (urgent) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "radio${System.nanoTime()}")
    }

    fun stop() { if (ready) tts.stop(); pending = 0; main.post { onSpeaking(false) } }

    fun shutdown() { tts.stop(); tts.shutdown() }
}

// ======================================================================================
// Voice in (speech to text, offline when the phone has the offline pack)
// ======================================================================================

/**
 * Microphone input with three ways in:
 *  - [listenOnce]: open the mic now (on-screen button, volume key, headset button, PC hotkey);
 *  - wake word: while [setWake] is on it listens in a loop and opens by itself when it hears one of [wakeWords];
 *  - both pause while the engineer is speaking so the phone does not hear itself.
 * Uses Android's SpeechRecognizer with EXTRA_PREFER_OFFLINE, so no cloud is needed when the offline
 * English pack is installed (Settings, System, Languages, Voice input / Google offline speech recognition).
 */
class VoiceInput(
    private val context: Context,
    private val onQuestion: (String) -> Unit,
    private val onState: (String) -> Unit,
) {
    private enum class Mode { OFF, WAKE, ASK }

    private val main = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    private var mode = Mode.OFF
    private var wakeOn = false
    private var paused = false
    private var preferOffline = true
    private var currentSessionId = 0L
    private var errorStreak = 0
    var wakeWords: List<String> = listOf("engineer")
    val available get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun setWake(on: Boolean) = main.post {
        wakeOn = on
        if (on && mode == Mode.OFF) { mode = Mode.WAKE; begin(++currentSessionId) }
        if (!on && mode == Mode.WAKE) { mode = Mode.OFF; stopRec(); onState("Mic off") }
    }

    /** Open the microphone for one question. */
    fun listenOnce() = main.post {
        val sess = ++currentSessionId
        stopRec()
        mode = Mode.ASK
        beep()
        // Wait 160 ms for the beep to finish playing and audio focus to clear
        main.postDelayed({
            if (currentSessionId == sess && mode == Mode.ASK) begin(sess)
        }, 160)
    }

    fun pause() = main.post { paused = true; stopRec() }
    fun resume() = main.post {
        paused = false
        if (mode != Mode.OFF) {
            val sess = ++currentSessionId
            main.postDelayed({ if (currentSessionId == sess) begin(sess) }, 350)
        }
    }

    fun shutdown() = main.post {
        currentSessionId++
        mode = Mode.OFF
        stopRec()
        try { rec?.destroy() } catch (_: Exception) {}
        rec = null
    }

    private fun beep() {
        try { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 65).startTone(ToneGenerator.TONE_PROP_BEEP, 90) } catch (_: Exception) { }
    }

    private fun stopRec() {
        try { rec?.cancel() } catch (_: Exception) { }
    }

    private fun begin(sessionId: Long) {
        if (sessionId != currentSessionId || paused || mode == Mode.OFF) return
        if (!available) { onState("Speech recognition is not available on this phone"); mode = Mode.OFF; return }
        if (rec == null) {
            try {
                rec = SpeechRecognizer.createSpeechRecognizer(context).also { it.setRecognitionListener(listener) }
            } catch (e: Exception) {
                onState("Recognizer error: ${e.message}")
                mode = Mode.OFF
                return
            }
        }
        val sysLocale = Locale.getDefault()
        val lang = if (sysLocale.language == "en") sysLocale.toLanguageTag() else "en-US"
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
            if (preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 2000L)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
        try {
            rec?.startListening(i)
            onState(if (mode == Mode.ASK) "Listening… ask your engineer" else "Listening for \"${wakeWords.firstOrNull() ?: "engineer"}\"")
        } catch (e: Exception) {
            onState("Mic error: ${e.message}")
            retry(sessionId, 1000)
        }
    }

    private fun retry(sessionId: Long, delayMs: Long) {
        if (mode == Mode.OFF || sessionId != currentSessionId) return
        main.postDelayed({ if (sessionId == currentSessionId) begin(sessionId) }, delayMs)
    }

    private fun afterAnswer() {
        mode = if (wakeOn) Mode.WAKE else Mode.OFF
        if (mode == Mode.OFF) onState("Mic off")
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onError(error: Int) {
            if (mode == Mode.OFF) return
            val sess = currentSessionId
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    onState("Microphone permission needed")
                    mode = Mode.OFF
                    return
                }
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                    if (preferOffline) {
                        preferOffline = false
                        onState("Offline speech pack unavailable, using system voice…")
                        retry(sess, 250)
                        return
                    }
                    onState("Install English speech recognition in phone settings")
                    mode = Mode.OFF
                    return
                }
                SpeechRecognizer.ERROR_CLIENT -> {
                    // Stale client cancellation from previous session; do not terminate
                    return
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    try { rec?.destroy() } catch (_: Exception) {}
                    rec = null
                    retry(sess, 800)
                    return
                }
            }
            if (mode == Mode.ASK && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                onState("Didn't catch that, tap TALK to speak again")
                afterAnswer()
                if (mode == Mode.WAKE) retry(sess, 800)
                return
            }
            errorStreak++
            retry(sess, if (errorStreak > 5) 2500 else 450)
        }

        override fun onResults(results: Bundle?) {
            errorStreak = 0
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
            if (text.isEmpty()) { retry(currentSessionId, 300); return }
            when (mode) {
                Mode.ASK -> { onState("Heard: $text"); afterAnswer(); onQuestion(text) }
                Mode.WAKE -> {
                    val low = text.lowercase()
                    val hit = wakeWords.map { it.lowercase() }.firstOrNull { low.contains(it) }
                    if (hit == null) { retry(currentSessionId, 200); return }
                    val rest = low.substringAfter(hit).trim().trimStart(',', '.', ' ')
                    if (rest.split(' ').filter { it.isNotBlank() }.size >= 2) {
                        onState("Heard: $rest"); onQuestion(rest)
                        retry(currentSessionId, 900)
                    } else {
                        val sess = ++currentSessionId
                        mode = Mode.ASK; beep()
                        main.postDelayed({ if (currentSessionId == sess && mode == Mode.ASK) begin(sess) }, 160)
                    }
                }
                Mode.OFF -> {}
            }
        }
    }
}

// ======================================================================================
// Optional on-device language model (Google LiteRT-LM)
// ======================================================================================

class LlmBrain(private val context: Context) {
    private var engine: Engine? = null
    val loaded get() = engine != null
    var backendUsed = ""; private set

    /**
     * Tries the CPU backend first and then the GPU, with and without the compile cache, and reports every
     * failure. A stale or half-written cache from an earlier failed load is a common reason for a
     * "Failed to create engine" error, so the cache is wiped before the retry.
     */
    suspend fun load(path: String): Result<Unit> = withContext(Dispatchers.Default) {
        close()
        val file = File(path)
        val problems = ArrayList<String>()
        if (!file.exists() || file.length() < 1_000_000) {
            return@withContext Result.failure(IllegalStateException("Model file is missing or too small (${file.length()} bytes). Copy it again."))
        }

        // Clean stale engine caches to prevent corrupt FlatBuffer cache reads
        try { context.cacheDir.listFiles()?.forEach { it.deleteRecursively() } } catch (_: Exception) {}

        data class LoadAttempt(
            val name: String,
            val backend: () -> Backend,
            val useCache: Boolean,
            val actType: ActivationDataType? = null,
        )

        val attempts = listOf(
            LoadAttempt("GPU (FP32)", { Backend.GPU() }, useCache = false, actType = ActivationDataType.FLOAT32),
            LoadAttempt("GPU", { Backend.GPU() }, useCache = false),
            LoadAttempt("CPU", { Backend.CPU() }, useCache = false),
            LoadAttempt("CPU with cache", { Backend.CPU() }, useCache = true),
        )
        for (a in attempts) {
            try {
                val cfg = EngineConfig(
                    modelPath = path,
                    backend = a.backend(),
                    cacheDir = if (a.useCache) context.cacheDir.path else null,
                    activationDataType = a.actType,
                )
                val e = Engine(cfg)
                e.initialize()
                engine = e
                backendUsed = a.name
                return@withContext Result.success(Unit)
            } catch (t: Throwable) {
                val msg = t.message ?: t.javaClass.simpleName
                problems += "${a.name}: $msg"
            }
        }

        val hasFlatbufferErr = problems.any { it.contains("Invalid flatbuffer") || it.contains("Failed to load model from buffer") }
        val info = if (hasFlatbufferErr) {
            "Model file is invalid or corrupted (FlatBuffer error).\n" +
            "1. Ensure you downloaded the exact 'gemma-4-E2B-it.litertlm' file from Hugging Face (litert-community/gemma-4-E2B-it-litert-lm).\n" +
            "2. Re-copy the file to your phone and select it again."
        } else {
            problems.joinToString("\n")
        }

        Result.failure(IllegalStateException("File ${file.length() / 1_000_000} MB.\n$info"))
    }

    /** One short, self-contained question and answer. */
    suspend fun reply(system: String, prompt: String): String = withContext(Dispatchers.Default) {
        val e = engine ?: error("AI model not loaded")
        val cfg = ConversationConfig(
            systemInstruction = Contents.of(system),
            samplerConfig = SamplerConfig(topK = 40, topP = 0.90, temperature = 0.45),
            thinkingConfig = ThinkingConfig(enableThinking = false),
            maxOutputToken = 200,
        )
        e.createConversation(cfg).use { conv ->
            val sb = StringBuilder()
            conv.sendMessageAsync(
                prompt,
                repetitionPenaltyConfig = RepetitionPenaltyConfig(
                    repetitionPenalty = 1.18f,
                    presencePenalty = 0.15f,
                    frequencyPenalty = 0.1f,
                    windowSize = 64,
                ),
                noRepeatNgramConfig = NoRepeatNgramConfig(
                    noRepeatNgramSize = 4,
                    windowSize = 64,
                ),
            ).collect { sb.append(it.toString()) }
            clean(sb.toString())
        }
    }

    private fun clean(raw: String): String {
        var t = raw.replace(Regex("(?s)<think>.*?</think>"), "").replace(Regex("(?s)<\\|channel>.*?<channel\\|>"), "")
        t = t.replace(Regex("^\\s*(ENGINEER REPLY|Engineer|ENGINEER)\\s*[:\\-]\\s*", RegexOption.IGNORE_CASE), "")
        // Strip CJK ideographs, hiragana, katakana, hangul, cyrillic
        t = t.replace(Regex("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}\\p{IsCyrillic}]"), "")
        // Strip weird accented characters resulting from token corruption like HoldÁ
        t = t.replace(Regex("[^\\x20-\\x7E°’‘“”'\"—–\\n]"), "")
        // Fix broken token concats like Hold00s or 00.10s
        t = t.replace(Regex("(?<=[A-Za-z])00s"), " 0.0s")
        t = t.replace(Regex("(?<=[A-Za-z])00(?=\\d)"), " ")
        t = t.replace(Regex("\\s{2,}"), " ")
        return t.trim().trim('"')
    }

    fun close() { try { engine?.close() } catch (_: Exception) { }; engine = null }
}
