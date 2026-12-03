package com.f1pit.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f1pit.app.ui.Bg
import com.f1pit.app.ui.DamageScreen
import com.f1pit.app.ui.Dashboard
import com.f1pit.app.ui.EngineerScreen
import com.f1pit.app.ui.PaceScreen
import com.f1pit.app.ui.PanelBg
import com.f1pit.app.ui.RaceScreen
import com.f1pit.app.ui.SettingsScreen
import com.f1pit.app.ui.StrategyScreen

@Composable
fun App(vm: MainVm) {
    var tab by remember { mutableIntStateOf(0) }
    val frame by vm.frame.collectAsStateWithLifecycle()
    val ins by vm.insights.collectAsStateWithLifecycle()
    val trace by vm.trace.collectAsStateWithLifecycle()
    val radio by vm.radio.collectAsStateWithLifecycle()
    val shape by vm.trackShape.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val status by vm.receiverStatus.collectAsStateWithLifecycle()
    val aiStatus by vm.aiStatus.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val micState by vm.micState.collectAsStateWithLifecycle()
    val aiLast by vm.aiLast.collectAsStateWithLifecycle()
    val ips by vm.localIps.collectAsStateWithLifecycle()
    val sender by vm.sender.collectAsStateWithLifecycle()
    val hotkey by vm.hotkeyStatus.collectAsStateWithLifecycle()
    val best by vm.speedBest.collectAsStateWithLifecycle()
    val last by vm.speedLast.collectAsStateWithLifecycle()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importModel(it) } }
    val pickModel = { picker.launch(arrayOf("*/*")) }
    val ctx = LocalContext.current
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> vm.micPermission(ok) }
    val askMic = {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            vm.micPermission(granted = true)
        } else micPerm.launch(Manifest.permission.RECORD_AUDIO)
    }
    LaunchedEffect(Unit) { askMic() }
    val talk = { if (vm.micGranted()) vm.onPushToTalk() else askMic() }

    Row(Modifier.fillMaxSize().background(Bg)) {
        NavigationRail(Modifier.width(72.dp).fillMaxHeight(), containerColor = PanelBg) {
            Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState())) {
                val names = listOf("Dash", "Damage", "Race", "Pace", "Strategy", "Radio", "Setup")
                val icons = listOf("◉", "⚑", "▦", "∿", "◈", "✉", "⚙")
                names.forEachIndexed { i, name ->
                    NavigationRailItem(selected = tab == i, onClick = { tab = i }, icon = { Text(icons[i]) }, label = { Text(name, fontSize = 9.sp, maxLines = 1) })
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxSize()) {
            when (tab) {
                0 -> Dashboard(frame, ins, trace, radio.lastOrNull { it.topic != "you" }, prefs.wheelDeg, talk, micState, ips, sender)
                1 -> DamageScreen(frame)
                2 -> RaceScreen(frame, shape, prefs.customTeamColor)
                3 -> PaceScreen(frame, ins, best, last)
                4 -> StrategyScreen(frame, ins)
                5 -> EngineerScreen(radio, aiStatus, aiLast, busy, micState, { vm.ask(it) }, talk, pickModel)
                else -> SettingsScreen(
                    prefs, status, aiStatus, ips, sender, hotkey, micState,
                    { vm.setPort(it) }, { vm.setListening(it) }, { on, fmt -> vm.setDemo(on, fmt) }, { vm.setVoice(it) }, { vm.setVoiceRate(it) },
                    { vm.setCues(it) }, { vm.setPersona(it) }, { vm.setWheelDeg(it) }, { vm.setAiDebrief(it) }, { vm.setAiRewrite(it) },
                    { on -> vm.setWake(on); if (on) askMic() }, { vm.setWakeWord(it) }, { vm.setVolumeKeys(it) }, { vm.setPcHotkey(it) }, { vm.refreshIps() }, pickModel,
                    { vm.clearModel() }, { vm.setCustomTeamColor(it) },
                )
            }
        }
    }
}
