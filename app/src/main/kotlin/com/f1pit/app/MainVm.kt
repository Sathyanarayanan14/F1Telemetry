package com.f1pit.app

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.f1pit.core.Advisor
import com.f1pit.core.Analyst
import com.f1pit.core.DemoSource
import com.f1pit.core.Frame
import com.f1pit.core.Insights
import com.f1pit.core.Intent
import com.f1pit.core.Persona
import com.f1pit.core.Phrasebook
import com.f1pit.core.Radio
import com.f1pit.core.RaceEngineer
import com.f1pit.core.TelemetryStore
import com.f1pit.core.TrackMaps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.math.hypot

data class TracePt(val thr: Float, val brk: Float)

data class Prefs(
    val port: Int = 20777,
    val listening: Boolean = true,
    val demo: Boolean = false,
    val demoFormat: Int = 2026,
    val voice: Boolean = true,
    val voiceRate: Float = 1.12f,
    val cues: Boolean = true,
    val persona: Persona = Persona.DIRECT,
    val wheelDeg: Float = 360f,
    val aiDebrief: Boolean = false,
    val aiRewrite: Boolean = false,
    val modelPath: String = "",
    val wake: Boolean = false,
    val wakeWord: String = "engineer",
    val volumeKeys: Boolean = true,
    val pcHotkey: Boolean = true,
    val hotkeyPort: Int = 20778,
    val customTeamColor: Int = 0,
)

class MainVm(app: Application) : AndroidViewModel(app) {
    private val sp = app.getSharedPreferences("f1pit", Context.MODE_PRIVATE)

    val store = TelemetryStore()
    private val analyst = Analyst()
    private val radioWords = Phrasebook(seed = System.nanoTime(), persona = Persona.DIRECT)
    private val engineer = RaceEngineer(pb = radioWords)
    private val advisor = Advisor(Phrasebook(seed = 77, persona = Persona.DIRECT))
    private val receiver = UdpReceiver(store, viewModelScope)
    val brain = LlmBrain(app)
    private val llmLock = Mutex()
    private var speaking = false
    private val voice = Voice(app) { s -> speaking = s; if (s) mic.pause() else mic.resume() }
    private val mic = VoiceInput(app, { q -> ask(q, spoken = true) }, { micState.value = it })
    private val commands = CommandListener(viewModelScope) { onPushToTalk() }
    private var demoSource: DemoSource? = null

    val receiverStatus: StateFlow<String> = receiver.status
    val sender: StateFlow<String> = receiver.sender
    val hotkeyStatus: StateFlow<String> = commands.status
    val micState = MutableStateFlow("Mic off")
    val frame = MutableStateFlow(Frame())
    val insights = MutableStateFlow(Insights())
    val trace = MutableStateFlow<List<TracePt>>(emptyList())
    val radio = MutableStateFlow<List<Radio>>(emptyList())
    val trackShape = MutableStateFlow<List<Offset>>(emptyList())
    val aiStatus = MutableStateFlow("Smart engineer active (no language model loaded)")
    /** What the language model did on its last call: accepted, rejected and why, or how long it took. */
    val aiLast = MutableStateFlow("")
    val busy = MutableStateFlow(false)
    val speedBest = MutableStateFlow<FloatArray?>(null)
    val speedLast = MutableStateFlow<FloatArray?>(null)
    val localIps = MutableStateFlow<List<String>>(emptyList())

    val prefs = MutableStateFlow(
        Prefs(
            port = sp.getInt("port", 20777), demo = false, demoFormat = sp.getInt("demoFormat", 2026),
            voice = sp.getBoolean("voice", true), voiceRate = sp.getFloat("voiceRate", 1.12f),
            cues = sp.getBoolean("cues", true),
            persona = runCatching { Persona.valueOf(sp.getString("persona", "DIRECT")!!) }.getOrDefault(Persona.DIRECT),
            wheelDeg = sp.getFloat("wheelDeg", 360f), aiDebrief = sp.getBoolean("aiDebrief", false),
            aiRewrite = sp.getBoolean("aiRewriteV2", false),
            modelPath = sp.getString("modelPath", "") ?: "",
            wake = sp.getBoolean("wake", false), wakeWord = sp.getString("wakeWord", "engineer") ?: "engineer",
            volumeKeys = sp.getBoolean("volumeKeys", true), pcHotkey = sp.getBoolean("pcHotkey", true),
            hotkeyPort = sp.getInt("hotkeyPort", 20778),
            customTeamColor = sp.getInt("customTeamColor", 0),
        )
    )

    private var tick = 0
    private var lastTrackId = -99
    private var lastShapePt: Offset? = null
    private val shape = ArrayList<Offset>()
    private var loop: Job? = null
    private var lastVersion = -1
    private var micAllowed = false

    init {
        applyPrefs()
        receiver.start(prefs.value.port)
        if (prefs.value.pcHotkey) commands.start(prefs.value.hotkeyPort)
        
        // Crash Guard: if previous session crashed during model loading, disable auto-load
        val loadStatus = sp.getString("modelLoadStatus", "IDLE")
        if (loadStatus == "LOADING") {
            sp.edit().putString("modelPath", "").putString("modelLoadStatus", "CRASHED").apply()
            prefs.value = prefs.value.copy(modelPath = "")
            aiStatus.value = "Previous model crashed during load and was safely disabled.\nNote: Qwen 3 is not supported by LiteRT-LM. Use Gemma 4 E2B or Gemma 3."
        } else {
            prefs.value.modelPath.takeIf { it.isNotEmpty() && File(it).exists() }?.let { loadModel(it) }
        }

        loop = viewModelScope.launch(Dispatchers.Default) { runLoop() }
        refreshIps()
    }

    fun refreshIps() { localIps.value = Net.localIps(getApplication()) }

    private fun applyPrefs() {
        val p = prefs.value
        radioWords.persona = p.persona
        advisor.pb.persona = p.persona
        engineer.cuesEnabled = p.cues
        voice.rate = p.voiceRate
        mic.wakeWords = listOf(p.wakeWord, "engineer", "radio").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    private suspend fun kotlinx.coroutines.CoroutineScope.runLoop() {
        val t = ArrayList<TracePt>(160)
        var ipTick = 0
        while (isActive) {
            demoSource?.step(1f / 30f)
            val f = store.snapshot()
            val ins = analyst.update(f)
            frame.value = f
            insights.value = ins
            tick++
            if (++ipTick % 300 == 0 && !f.connected) refreshIps()

            if (tick % 2 == 0) {
                t.add(TracePt(f.p.throttle, f.p.brake)); if (t.size > 150) t.removeAt(0)
                trace.value = t.toList()
            }
            if (ins.lapVersion != lastVersion) {
                lastVersion = ins.lapVersion
                speedBest.value = analyst.recorder.refSpeed?.copyOf()
            }
            if (ins.report != null) speedLast.value = analyst.recorder.lastSpeed?.copyOf()
            updateShape(f)

            val out = engineer.update(f, ins)
            for (r in out) deliver(r, f, ins)
            if (ins.report != null && prefs.value.aiDebrief && brain.loaded) viewModelScope.launch { debrief(f, ins) }
            delay(33)
        }
    }

    /** A radio call from the rule engine. Non-urgent calls are re-worded by the language model when it is loaded. */
    private fun deliver(r: Radio, f: Frame, ins: Insights) {
        val rewrite = brain.loaded && prefs.value.aiRewrite && r.priority in 1..2 && r.topic != "you"
        if (!rewrite) { say(r); return }
        viewModelScope.launch {
            val t0 = System.currentTimeMillis()
            val facts = advisor.factSheet(f, ins)
            val prompt = "FACTS:\n$facts\nEVENT / RADIO CALL: ${r.text}\n" +
                "CRITICAL: Speak ONLY in clean, real English words (no mashed words, no repetition loops, no foreign characters). " +
                "ALWAYS use drivers' FULL names from FACTS (never 3-letter codes or shortened nicknames). " +
                "Deliver this as a crisp F1 race engineer on team radio — keep the exact meaning and numbers, max 2 short sentences."
            val text = withTimeoutOrNull(6500) {
                llmLock.withLock { runCatching { brain.reply(Advisor.systemPrompt(prefs.value.persona), prompt) }.getOrNull() }
            }
            val ok = text != null && advisor.grounded(text, facts + " " + r.text)
            aiLast.value = if (text == null) "Rewrite timed out, used rule text" else if (ok) "Rewrote '${r.topic}' in ${System.currentTimeMillis() - t0} ms" else "Rewrite rejected, used rule text"
            say(if (ok) r.copy(text = text, cat = r.cat) else r, ai = ok)
        }
    }

    private fun say(r: Radio, ai: Boolean = false) {
        radio.value = (radio.value + (if (ai) r.copy(cat = "ai") else r)).takeLast(100)
        if (prefs.value.voice) voice.speak(r.text, r.priority >= 3)
    }

    private fun updateShape(f: Frame) {
        if (f.trackId != lastTrackId) {
            lastTrackId = f.trackId
            shape.clear()
            lastShapePt = null
            val pre = TrackMaps.forTrack(f.trackId)
            if (pre != null) {
                val list = ArrayList<Offset>(pre.xs.size)
                for (i in pre.xs.indices) list.add(Offset(pre.xs[i], pre.zs[i]))
                shape.addAll(list)
                trackShape.value = list
                return
            }
            trackShape.value = emptyList()
        }
        if (TrackMaps.forTrack(f.trackId) != null) return
        val me = f.rows.firstOrNull { it.isPlayer } ?: return
        if (f.p.lapNum > 2 && shape.size > 200) return
        val pt = Offset(me.x, me.z)
        val last = lastShapePt
        if (last == null || hypot(pt.x - last.x, pt.y - last.y) > 10f) {
            shape.add(pt); lastShapePt = pt
            if (shape.size % 5 == 0) trackShape.value = shape.toList()
        }
    }

    // ---------- settings ----------
    fun setPort(port: Int) {
        sp.edit().putInt("port", port).apply()
        prefs.value = prefs.value.copy(port = port)
        if (!prefs.value.demo && prefs.value.listening) receiver.start(port)
    }

    fun setListening(on: Boolean) {
        prefs.value = prefs.value.copy(listening = on)
        if (on) receiver.start(prefs.value.port) else receiver.stop()
    }

    fun setDemo(on: Boolean, format: Int = prefs.value.demoFormat) {
        sp.edit().putInt("demoFormat", format).apply()
        prefs.value = prefs.value.copy(demo = on, demoFormat = format)
        store.reset()
        analyst.reset(); engineer.reset()
        demoSource = if (on) DemoSource(store, format) else null
    }

    fun setVoice(on: Boolean) { sp.edit().putBoolean("voice", on).apply(); prefs.value = prefs.value.copy(voice = on) }
    fun setVoiceRate(v: Float) { sp.edit().putFloat("voiceRate", v).apply(); prefs.value = prefs.value.copy(voiceRate = v); applyPrefs() }
    fun setCues(on: Boolean) { sp.edit().putBoolean("cues", on).apply(); prefs.value = prefs.value.copy(cues = on); applyPrefs() }
    fun setPersona(p: Persona) { sp.edit().putString("persona", p.name).apply(); prefs.value = prefs.value.copy(persona = p); applyPrefs() }
    fun setWheelDeg(v: Float) { sp.edit().putFloat("wheelDeg", v).apply(); prefs.value = prefs.value.copy(wheelDeg = v) }
    fun setAiDebrief(on: Boolean) { sp.edit().putBoolean("aiDebrief", on).apply(); prefs.value = prefs.value.copy(aiDebrief = on) }
    fun setAiRewrite(on: Boolean) { sp.edit().putBoolean("aiRewriteV2", on).apply(); prefs.value = prefs.value.copy(aiRewrite = on) }
    fun setVolumeKeys(on: Boolean) { sp.edit().putBoolean("volumeKeys", on).apply(); prefs.value = prefs.value.copy(volumeKeys = on) }
    fun setWakeWord(w: String) { sp.edit().putString("wakeWord", w).apply(); prefs.value = prefs.value.copy(wakeWord = w); applyPrefs() }
    fun setCustomTeamColor(argb: Int) { sp.edit().putInt("customTeamColor", argb).apply(); prefs.value = prefs.value.copy(customTeamColor = argb) }
    fun setPcHotkey(on: Boolean) {
        sp.edit().putBoolean("pcHotkey", on).apply(); prefs.value = prefs.value.copy(pcHotkey = on)
        if (on) commands.start(prefs.value.hotkeyPort) else commands.stop()
    }

    // ---------- microphone ----------
    /** Called by the activity once the RECORD_AUDIO permission has been granted or refused. */
    fun micPermission(granted: Boolean) {
        micAllowed = granted
        if (!granted) { micState.value = "Microphone permission refused"; return }
        if (prefs.value.wake) mic.setWake(true)
    }

    fun micGranted() = micAllowed

    fun setWake(on: Boolean) {
        sp.edit().putBoolean("wake", on).apply(); prefs.value = prefs.value.copy(wake = on)
        if (micAllowed) mic.setWake(on)
    }

    /** Volume key, headset button, on-screen mic or the PC hotkey. */
    fun onPushToTalk() {
        if (!micAllowed) { micState.value = "Grant the microphone permission first (Setup tab)"; return }
        voice.stop()
        mic.listenOnce()
    }

    // ---------- optional language model ----------
    /** Copies the picked .litertlm file into app storage (the runtime needs a real file path) and loads it. */
    fun importModel(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            busy.value = true
            aiStatus.value = "Copying model file…"
            try {
                val app = getApplication<Application>()
                val cr = app.contentResolver
                var expectedSize = -1L
                try {
                    cr.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                            if (idx >= 0) expectedSize = cursor.getLong(idx)
                        }
                    }
                } catch (_: Exception) { }

                val dest = File(app.filesDir, "model.litertlm")
                if (dest.exists()) dest.delete()

                var total = 0L
                val stream = cr.openInputStream(uri) ?: throw IllegalStateException("Could not open selected file stream.")
                stream.use { i ->
                    dest.outputStream().use { o ->
                        val buf = ByteArray(1 shl 20)
                        var n: Int
                        while (i.read(buf).also { n = it } > 0) {
                            o.write(buf, 0, n)
                            total += n
                            if (total % (64L shl 20) < (1 shl 20)) {
                                aiStatus.value = "Copying model file… ${total / 1_000_000} MB"
                            }
                        }
                        o.flush()
                    }
                }

                if (expectedSize > 0 && dest.length() != expectedSize) {
                    throw IllegalStateException("Copy incomplete: got ${dest.length() / 1_000_000} MB of ${expectedSize / 1_000_000} MB. Please re-copy.")
                }

                loadModel(dest.absolutePath)
            } catch (e: Exception) {
                aiStatus.value = "Could not copy model: ${e.message}"
                busy.value = false
            }
        }
    }

    private fun loadModel(path: String) {
        viewModelScope.launch {
            busy.value = true
            aiStatus.value = "Loading language model…"
            sp.edit().putString("modelLoadStatus", "LOADING").apply()
            val r = brain.load(path)
            if (r.isSuccess) {
                sp.edit().putString("modelPath", path).putString("modelLoadStatus", "SUCCESS").apply()
                prefs.value = prefs.value.copy(modelPath = path)
                aiStatus.value = "Language model ready (${brain.backendUsed}, on-device, offline)"
            } else {
                sp.edit().putString("modelPath", "").putString("modelLoadStatus", "FAILED").apply()
                prefs.value = prefs.value.copy(modelPath = "")
                aiStatus.value = "Language model failed to load.\n${r.exceptionOrNull()?.message}\nThe smart engineer still works."
            }
            busy.value = false
        }
    }

    fun clearModel() {
        brain.close()
        val f = File(getApplication<Application>().filesDir, "model.litertlm")
        try { if (f.exists()) f.delete() } catch (_: Exception) {}
        sp.edit().putString("modelPath", "").putString("modelLoadStatus", "IDLE").apply()
        prefs.value = prefs.value.copy(modelPath = "")
        aiStatus.value = "Language model cleared. Rule engine active."
    }

    // ---------- talking to the engineer ----------
    /**
     * The intent classifier and strategist always produce a correct, number-checked answer. With a language
     * model loaded it is given the full facts plus that analysis and writes the reply itself; the reply is used
     * only if every number in it comes from the data, otherwise the analysis text is used and the Radio tab says why.
     */
    fun ask(question: String, spoken: Boolean = false) {
        if (question.isBlank()) return
        val f = frame.value; val ins = insights.value
        post(Radio((if (spoken) "You (voice): " else "You: ") + question, 0, "you", System.currentTimeMillis()))
        viewModelScope.launch {
            busy.value = true
            val ans = withContext(Dispatchers.Default) { advisor.answer(question, f, ins) }
            var text = ans.text
            var cat = "rules"
            if (brain.loaded && ans.intent != Intent.THANKS && ans.intent != Intent.RADIO_CHECK) {
                val facts = advisor.factSheet(f, ins)
                val t0 = System.currentTimeMillis()
                val prompt = advisor.llmPrompt(question, f, ins, ans.text)
                val r = withTimeoutOrNull(25_000) {
                    llmLock.withLock { runCatching { brain.reply(Advisor.systemPrompt(prefs.value.persona), prompt) }.onFailure { aiLast.value = "AI error: ${it.message}" }.getOrNull() }
                }
                val dt = System.currentTimeMillis() - t0
                when {
                    r == null -> aiLast.value = "AI gave no answer in $dt ms, used the rule engine"
                    r.isBlank() -> aiLast.value = "AI reply was empty, used the rule engine"
                    !advisor.grounded(r, facts + " " + ans.text + " " + question) -> aiLast.value = "AI reply rejected because it used numbers that are not in the data: \"${r.take(80)}\""
                    else -> { text = r; cat = "ai"; aiLast.value = "AI answered in $dt ms" }
                }
            }
            val rad = Radio(text, 2, "answer", System.currentTimeMillis(), cat)
            radio.value = (radio.value + rad).takeLast(100)
            if (prefs.value.voice) voice.speak(text, true)
            busy.value = false
        }
    }

    private suspend fun debrief(f: Frame, ins: Insights) {
        val rep = ins.report ?: return
        if (rep.isInLap || rep.isOutLap) return // NEVER debrief in-laps or out-laps!
        val draft = advisor.compose(Intent.IMPROVE, f, ins)
        val q = "Give me a short debrief of the lap I just did and one thing to improve."
        val facts = advisor.factSheet(f, ins)
        val r = withTimeoutOrNull(25_000) {
            llmLock.withLock { runCatching { brain.reply(Advisor.systemPrompt(prefs.value.persona), advisor.llmPrompt(q, f, ins, draft)) }.getOrNull() }
        } ?: return
        if (!advisor.grounded(r, "$facts $draft")) return
        post(Radio(r, 2, "debrief", System.currentTimeMillis(), "ai"))
        if (prefs.value.voice) voice.speak(r, false)
    }

    private fun post(r: Radio) { radio.value = (radio.value + r).takeLast(100) }

    override fun onCleared() {
        loop?.cancel(); receiver.stop(); commands.stop(); mic.shutdown(); brain.close(); voice.shutdown()
    }
}
