package com.f1pit.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1pit.app.Prefs
import com.f1pit.core.Persona

@Composable
private fun SwitchRow(label: String, sub: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(label, color = TextHi, fontSize = 13.sp); Label(sub, Muted, 10.sp) }
        Switch(on, set)
    }
}

private val customColorOptions = listOf(
    0 to "Auto",
    0xFF10B981.toInt() to "Green",
    0xFF1E41FF.toInt() to "Blue",
    0xFF27F4D2.toInt() to "Cyan",
    0xFFE8002D.toInt() to "Red",
    0xFFFF8000.toInt() to "Orange",
    0xFFFACC15.toInt() to "Yellow",
    0xFFC084FC.toInt() to "Purple",
    0xFFFF87BC.toInt() to "Pink",
    0xFFF1F5F9.toInt() to "White",
)

@Composable
fun SettingsScreen(
    prefs: Prefs, status: String, aiStatus: String, ips: List<String>, sender: String, hotkey: String, micState: String,
    setPort: (Int) -> Unit, setListening: (Boolean) -> Unit, setDemo: (Boolean, Int) -> Unit,
    setVoice: (Boolean) -> Unit, setVoiceRate: (Float) -> Unit, setCues: (Boolean) -> Unit, setPersona: (Persona) -> Unit,
    setWheelDeg: (Float) -> Unit, setAiDebrief: (Boolean) -> Unit, setAiRewrite: (Boolean) -> Unit,
    setWake: (Boolean) -> Unit, setWakeWord: (String) -> Unit, setVolumeKeys: (Boolean) -> Unit, setPcHotkey: (Boolean) -> Unit,
    refreshIps: () -> Unit, pickModel: () -> Unit, clearModel: () -> Unit,
    setCustomTeamColor: (Int) -> Unit,
) {
    var port by remember(prefs.port) { mutableStateOf(prefs.port.toString()) }
    var word by remember(prefs.wakeWord) { mutableStateOf(prefs.wakeWord) }
    Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Panel(Modifier.fillMaxWidth(), "Connect the game", accent = Cyan) {
                Label("Put this address in F1 25 → Settings → Telemetry → UDP IP Address:", Muted, 11.sp)
                if (ips.isEmpty()) {
                    Text("No Wi-Fi address found", color = Orange, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(vertical = 4.dp))
                    Label("Join the same Wi-Fi network as the PC (or turn the phone's hotspot on and join it from the PC), then tap Refresh.", Muted, 10.sp)
                } else ips.forEach { Big(it.substringBefore(' '), Cyan, 24.sp, Modifier.padding(top = 2.dp)); Label(it.substringAfter(' ', ""), Muted, 9.sp) }
                Label("Port ${prefs.port}   ·   UDP Telemetry: On   ·   Format: 2025 or 2026   ·   Rate 60 Hz", TextHi, 11.sp, Modifier.padding(top = 4.dp))
                Label(status + if (sender.isNotEmpty()) "   ·   receiving from $sender" else "   ·   nothing received yet", if (sender.isNotEmpty()) Green else Muted, 11.sp, Modifier.padding(top = 2.dp))
                TextButton(onClick = refreshIps) { Text("Refresh address") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, Modifier.weight(1f), singleLine = true, label = { Text("UDP port") })
                    Button(onClick = { port.toIntOrNull()?.let(setPort) }) { Text("Apply") }
                }
                SwitchRow("Listen for game data", "Turn off to free the port", prefs.listening, setListening)
            }
            Panel(Modifier.fillMaxWidth(), "Demo") {
                SwitchRow("Demo grid", "Simulated race, no game needed", prefs.demo) { setDemo(it, prefs.demoFormat) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(prefs.demoFormat == 2026, { setDemo(prefs.demo, 2026) }, { Text("2026 format") })
                    FilterChip(prefs.demoFormat == 2025, { setDemo(prefs.demo, 2025) }, { Text("2025 format") })
                }
            }
            Panel(Modifier.fillMaxWidth(), "My Team / Custom Team colour") {
                Label("Auto reads your primary livery colour straight from F1 25/26 UDP packets for both you and your teammate. Pick a colour below to override it.", Muted, 10.sp)
                customColorOptions.chunked(5).forEach { chunk ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        chunk.forEach { (argb, label) ->
                            FilterChip(
                                selected = prefs.customTeamColor == argb,
                                onClick = { setCustomTeamColor(argb) },
                                label = { Text(label, fontSize = 10.sp, maxLines = 1) },
                                leadingIcon = if (argb != 0) {
                                    { Box(Modifier.size(10.dp).clip(CircleShape).background(Color(argb))) }
                                } else null,
                            )
                        }
                    }
                }
            }
            Panel(Modifier.fillMaxWidth(), "Steering wheel") {
                Label("Lock-to-lock rotation ${prefs.wheelDeg.toInt()}° (Default: 360° F1 authentic 1:1)", Muted, 10.sp)
                Slider(prefs.wheelDeg, setWheelDeg, valueRange = 180f..720f)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(prefs.wheelDeg == 360f, { setWheelDeg(360f) }, { Text("360° F1 1:1", fontSize = 10.sp) })
                    FilterChip(prefs.wheelDeg == 270f, { setWheelDeg(270f) }, { Text("270° Sim", fontSize = 10.sp) })
                    FilterChip(prefs.wheelDeg == 180f, { setWheelDeg(180f) }, { Text("180° Direct", fontSize = 10.sp) })
                    FilterChip(prefs.wheelDeg == 540f, { setWheelDeg(540f) }, { Text("540° GT", fontSize = 10.sp) })
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Panel(Modifier.fillMaxWidth(), "Talking to the engineer") {
                Label(micState, Cyan, 11.sp)
                SwitchRow("Wake word", "Say \"${prefs.wakeWord}\" (or \"radio\") and ask; the mic opens by itself", prefs.wake, setWake)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(word, { word = it.lowercase().take(20) }, Modifier.weight(1f), singleLine = true, label = { Text("Wake word") })
                    Button(onClick = { if (word.isNotBlank()) setWakeWord(word.trim()) }) { Text("Set") }
                }
                SwitchRow("Volume keys talk", "Press either volume button, or a Bluetooth headset button, to open the mic", prefs.volumeKeys, setVolumeKeys)
                SwitchRow("PC hotkey", "Receive TALK from the PC script (UDP ${prefs.hotkeyPort}). Run tools/pit_talk.py on the PC.", prefs.pcHotkey, setPcHotkey)
                if (hotkey.isNotEmpty()) Label(hotkey, Muted, 10.sp)
                Label("Uses offline/on-device speech recognition when available, or system voice input.", Muted, 9.sp, Modifier.padding(top = 4.dp))
            }
            Panel(Modifier.fillMaxWidth(), "Engineer") {
                SwitchRow("Voice", "Speak radio calls aloud", prefs.voice, setVoice)
                Label("Voice speed %.2f".format(prefs.voiceRate), Muted, 10.sp)
                Slider(prefs.voiceRate, setVoiceRate, valueRange = 0.8f..1.5f)
                SwitchRow("Corner cues", "Short reminders just before the corners you lose time in", prefs.cues, setCues)
                Label("Personality", Muted, 10.sp, Modifier.padding(top = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Persona.entries.forEach { p -> FilterChip(prefs.persona == p, { setPersona(p) }, { Text(p.label, fontSize = 11.sp) }) }
                }
            }
            Panel(Modifier.fillMaxWidth(), "Language model (optional)") {
                SelectionContainer { Text(aiStatus, color = Cyan, fontSize = 11.sp) }
                Label("Supported by LiteRT-LM: Gemma 4 E2B (gemma-4-E2B-it.litertlm, recommended), Gemma 3n, Gemma 3 1B, FunctionGemma.\nNote: Qwen 3 is unsupported by the LiteRT runtime.", Muted, 10.sp, Modifier.padding(vertical = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = pickModel) { Text("Choose model file") }
                    if (prefs.modelPath.isNotEmpty()) {
                        TextButton(onClick = clearModel) { Text("Clear / Unload model", color = Red) }
                    }
                }
                SwitchRow("Reword radio calls", "Off by default for fast, accurate radio. Turn on to let Gemma 4 rephrase alerts.", prefs.aiRewrite, setAiRewrite)
                SwitchRow("Lap debrief", "Language model comments after each lap", prefs.aiDebrief, setAiDebrief)
            }
        }
    }
}
