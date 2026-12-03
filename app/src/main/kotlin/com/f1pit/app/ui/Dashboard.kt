package com.f1pit.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1pit.app.TracePt
import com.f1pit.core.FL
import com.f1pit.core.FR
import com.f1pit.core.Fmt
import com.f1pit.core.Frame
import com.f1pit.core.Insights
import com.f1pit.core.Names
import com.f1pit.core.RL
import com.f1pit.core.RR
import com.f1pit.core.Radio
import com.f1pit.core.Tone
import com.f1pit.core.toneOf
import kotlin.math.abs

@Composable
fun Dashboard(
    f: Frame, ins: Insights, trace: List<TracePt>, lastRadio: Radio?, wheelDeg: Float,
    onMic: () -> Unit, micState: String, ips: List<String>, sender: String,
) {
    val p = f.p
    Column(Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StatusBar(f, ins)
        if (!f.connected) NoDataBanner(ips, sender)
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // ---------------- left: car ----------------
            Column(Modifier.weight(0.28f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TyrePanel(f, ins, Modifier.weight(1f))
                EnergyPanel(f, Modifier)
            }
            // ---------------- centre: driving ----------------
            Column(Modifier.weight(0.44f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Panel(Modifier.weight(1f).fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Big("${p.speedKph}", TextHi, 30.sp)
                            Label(" km/h", modifier = Modifier.padding(bottom = 4.dp))
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Row {
                                Big("%.1f".format(abs(p.gLat)), if (abs(p.gLat) > 3f) Orange else Cyan, 14.sp)
                                Label(" G lat  ", modifier = Modifier.padding(top = 3.dp))
                                Big("%.1f".format(abs(p.gLong)), if (p.gLong < -2f) Color(0xFFEF4444) else Cyan, 14.sp)
                                Label(" G long", modifier = Modifier.padding(top = 3.dp))
                            }
                        }
                    }
                    RevLeds(p.revLightsPct, Modifier.padding(vertical = 2.dp))
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PedalBar(p.brake, Color(0xFFEF4444), "BRAKE", Modifier.width(46.dp).fillMaxHeight())
                        SteeringWheel(
                            steer = { p.steer }, gear = p.gear, speedKph = p.speedKph, rpmPct = p.revLightsPct, drs = p.drs,
                            rotationDeg = wheelDeg, modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        PedalBar(p.throttle, Green, "THROTTLE", Modifier.width(46.dp).fillMaxHeight())
                    }
                    Box(Modifier.height(2.dp))
                    DeltaStrip(ins)
                }
                RadioTicker(lastRadio, onMic, micState)
            }
            // ---------------- right: timing ----------------
            Column(Modifier.weight(0.28f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TimingPanel(f, ins)
                GapsPanel(f, ins)
                Panel(Modifier.weight(1f).fillMaxWidth(), "Inputs · last 5 s") {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GBall(p.gLat, p.gLong, Modifier.weight(0.42f).fillMaxHeight())
                        TraceChart(trace, Modifier.weight(0.58f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

// ============ top status bar ============
@Composable
private fun StatusBar(f: Frame, ins: Insights) {
    val p = f.p
    Row(
        Modifier.fillMaxWidth().background(PanelBg, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(Names.track(f.trackId), color = TextHi, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Label(f.sessionLabel)
        if (f.sessionTimeLeft > 0 && !f.isRace) Label("%d:%02d left".format(f.sessionTimeLeft / 60, f.sessionTimeLeft % 60))
        Box(Modifier.weight(1f))
        when (f.safetyCar) { 1 -> Pill("SAFETY CAR", Yellow); 2 -> Pill("VSC", Yellow) }
        when (p.fiaFlag) { 2 -> Pill("BLUE FLAG", Blue); 3 -> Pill("YELLOW FLAG", Yellow) }
        if (p.pitLimiter) Pill("PIT LIMITER ${f.pitSpeedLimit}", Cyan)
        if (p.drs) Pill("DRS", Green) else if (p.drsAllowed) Pill("DRS READY", Green, filled = false)
        if (f.format == 2026) {
            if (p.overtakeActive) Pill("OVERTAKE", Orange)
            else if (p.overtakeAvailable) Pill("OT READY", Orange, filled = false)
            if (p.aeroStraightMode) Pill("STRAIGHT AERO", Cyan)
        }
        if (p.penaltiesSec > 0) Pill("+${p.penaltiesSec}s", Color(0xFFEF4444))
        if (p.warnings > 0) Pill("${p.warnings} WARN", Yellow, filled = false)
        if (p.lapInvalid) Pill("LAP INVALID", Color(0xFFEF4444), filled = false)
        val wx = Names.weather(f.weather)
        Label("$wx  ${f.trackTemp}°/${f.airTemp}°")
        val rain = f.forecast.firstOrNull { it.rainPct >= 50 && it.offsetMin > 0 }
        if (rain != null && f.weather < 3) Pill("RAIN ${rain.offsetMin}m", Blue, filled = false)
        Pill(if (f.connected) "${f.packetsPerSec} pkt/s" else "NO DATA", if (f.connected) Green else Color(0xFFEF4444), filled = false)
    }
}

// ============ tyres ============
@Composable
private fun TyrePanel(f: Frame, ins: Insights, modifier: Modifier) {
    val p = f.p
    Panel(modifier.fillMaxWidth(), "Tyres") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill(Names.compound(p.tyreCompound), compoundColor(p.tyreCompound))
            Label("${p.tyreAgeLaps} laps")
            Box(Modifier.weight(1f))
            if (ins.lapsToWear70 >= 0) Label("70% in ~${ins.lapsToWear70} laps", Orange)
        }
        Box(Modifier.height(4.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Cell("FL", p, FL, Modifier.weight(1f)); Cell("FR", p, FR, Modifier.weight(1f))
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Cell("RL", p, RL, Modifier.weight(1f)); Cell("RR", p, RR, Modifier.weight(1f))
            }
        }
        if (ins.degConfidence > 0.35f) {
            Box(Modifier.height(3.dp))
            Label("Pace loss ${"%.2f".format(ins.degSPerLap)} s per lap of tyre age", if (ins.degSPerLap > 0.15f) Orange else Muted, 9.sp)
        }
    }
}

@Composable
private fun Cell(name: String, p: com.f1pit.core.Player, i: Int, modifier: Modifier) {
    TyreCell(name, p.tyreWear[i], p.tyreSurface[i], p.tyreInner[i], p.tyrePressure[i], p.brakeTemp[i], p.slip.getOrElse(i) { 0f }, modifier)
}

// ============ fuel / ERS ============
@Composable
private fun EnergyPanel(f: Frame, modifier: Modifier) {
    val p = f.p
    Panel(modifier.fillMaxWidth(), "Fuel & energy") {
        val fuelFrac = if (p.fuelCapacity > 0) p.fuelInTank / p.fuelCapacity else 0f
        val margin = p.fuelRemainingLaps - f.lapsLeft
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Label("FUEL  %.1f kg".format(p.fuelInTank))
            val m = if (f.isRace && f.totalLaps > 0) "%+.1f laps".format(margin) else "%.1f laps".format(p.fuelRemainingLaps)
            Label(m, if (f.isRace && margin < 0) Color(0xFFEF4444) else Green)
        }
        HBar(fuelFrac, if (fuelFrac < 0.15f) Color(0xFFEF4444) else Cyan, Modifier.fillMaxWidth().padding(vertical = 2.dp))
        val ersFrac = p.ersStoreJ / 4_000_000f
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Label("ERS  ${(ersFrac * 100).toInt()}%")
            Label(Names.ersMode(p.ersDeployMode), Yellow)
        }
        HBar(ersFrac, Yellow, Modifier.fillMaxWidth().padding(vertical = 2.dp))
        Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Chip("BIAS", "${p.brakeBias}%", Cyan)
            Chip("MIX", Names.fuelMix(p.fuelMix), Purple)
        }
        if (p.wingFL > 8 || p.wingFR > 8 || p.wingRear > 8 || p.floor > 8 || p.engineDamage > 8 || p.gearboxDamage > 20) {
            Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val w = maxOf(p.wingFL, p.wingFR)
                if (w > 8) Chip("F.WING", "$w%", componentWearColor(w))
                if (p.wingRear > 8) Chip("R.WING", "${p.wingRear}%", componentWearColor(p.wingRear))
                if (p.floor > 8) Chip("FLOOR", "${p.floor}%", componentWearColor(p.floor))
                if (p.engineDamage > 8) Chip("ENG", "${p.engineDamage}%", componentWearColor(p.engineDamage))
            }
        }
    }
}

// ============ delta / predicted ============
@Composable
private fun DeltaStrip(ins: Insights) {
    val d = ins.deltaMs
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label("vs best", modifier = Modifier.width(44.dp))
        Box(Modifier.weight(1f)) { DeltaBar(d) }
        Big(
            if (d == null) "--.---" else Fmt.delta(d), when { d == null -> Muted; d <= 0 -> Green; else -> Color(0xFFEF4444) }, 18.sp,
            Modifier.width(88.dp), TextAlign.End,
        )
    }
    Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        TimeText("PREDICTED", if (ins.predictedMs > 0) Fmt.lap(ins.predictedMs) else "--:--.---", Cyan, size = 14.sp)
        TimeText("OPTIMAL", if (ins.optimalMs > 0) Fmt.lap(ins.optimalMs) else "--:--.---", Purple, size = 14.sp)
    }
}

@Composable
private fun RadioTicker(r: Radio?, onMic: () -> Unit, micState: String) {
    Row(
        Modifier.fillMaxWidth().height(42.dp).background(PanelBg, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Pill(if (r?.cat == "ai") "AI" else "RADIO", if (r?.cat == "ai") Cyan else Red)
        Column(Modifier.weight(1f)) {
            Text(r?.text ?: "Engineer standing by", color = if (r == null) Muted else TextHi, fontSize = 11.5.sp, maxLines = 2)
            if (micState.startsWith("Listening") || micState.startsWith("Heard")) Label(micState, Cyan, 9.sp)
        }
        androidx.compose.material3.Button(
            onClick = onMic, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            modifier = Modifier.height(30.dp),
        ) { Text(if (micState.startsWith("Listening")) "● LIVE" else "🎙 TALK", fontSize = 11.sp) }
    }
}

@Composable
private fun NoDataBanner(ips: List<String>, sender: String) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF2A1A12), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Pill("WAITING FOR GAME", Orange)
        val ip = ips.firstOrNull()?.substringBefore(' ')
        Text(
            if (ip != null) "In F1 25 set UDP IP Address to  $ip  (port 20777), UDP Telemetry ON." else "Connect this phone to the same Wi-Fi as the PC, then enter its IP in the game's UDP settings.",
            color = TextHi, fontSize = 12.sp, maxLines = 2, modifier = Modifier.weight(1f),
        )
    }
}

// ============ timing ============
@Composable
private fun TimingPanel(f: Frame, ins: Insights) {
    val p = f.p
    Panel(Modifier.fillMaxWidth(), "Timing") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Big("P${p.position}", Yellow, 24.sp)
            Column(Modifier.padding(start = 6.dp).weight(1f)) {
                Label("Lap ${p.lapNum}" + if (f.totalLaps > 0) " / ${f.totalLaps}" else "")
                if (p.gridPosition > 0 && f.isRace) {
                    val d = p.gridPosition - p.position
                    Label("grid P${p.gridPosition}  ${if (d > 0) "▲$d" else if (d < 0) "▼${-d}" else "="}", if (d > 0) Green else if (d < 0) Color(0xFFEF4444) else Muted, 9.sp)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Label("current", size = 9.sp)
                Big(Fmt.lap(p.currentLapMs), if (p.lapInvalid) Color(0xFFEF4444) else TextHi, 14.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val lastTone = when {
                p.lastLapMs <= 0 -> Tone.NONE
                f.bests.allLap > 0 && p.lastLapMs <= f.bests.allLap -> Tone.PURPLE
                f.bests.myLap > 0 && p.lastLapMs <= f.bests.myLap -> Tone.GREEN
                else -> Tone.YELLOW
            }
            TimeText("LAST", Fmt.lap(p.lastLapMs), toneColor(lastTone), size = 12.sp)
            TimeText("BEST", Fmt.lap(maxOf(p.bestLapMs, f.bests.myLap)), Green, size = 12.sp)
        }
        // sectors: this lap's completed sectors, otherwise the previous lap's
        val prev = f.laps.lastOrNull()
        val s1 = if (p.sector >= 1 && p.s1Ms > 0) p.s1Ms else prev?.s1 ?: 0
        val s2 = if (p.sector >= 2 && p.s2Ms > 0) p.s2Ms else prev?.s2 ?: 0
        val s3 = prev?.s3 ?: 0
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SectorBox(1, s1, toneOf(s1, f.bests.myS1, f.bests.allS1), p.sector == 0, Modifier.weight(1f))
            SectorBox(2, s2, toneOf(s2, f.bests.myS2, f.bests.allS2), p.sector == 1, Modifier.weight(1f))
            SectorBox(3, s3, toneOf(s3, f.bests.myS3, f.bests.allS3), p.sector == 2, Modifier.weight(1f))
        }
    }
}

@Composable
private fun GapsPanel(f: Frame, ins: Insights) {
    val p = f.p
    Panel(Modifier.fillMaxWidth(), "Gaps") {
        GapLine("AHEAD", p.aheadName, p.gapAheadMs, ins.aheadTrendS, closingIsGood = true)
        Box(Modifier.height(2.dp))
        GapLine("BEHIND", p.behindName, p.gapBehindMs, ins.behindTrendS, closingIsGood = false)
        if (f.isRace && p.position > 1 && p.gapLeaderMs > 0) {
            Label("Leader ${Fmt.gap(p.gapLeaderMs)}", modifier = Modifier.padding(top = 2.dp), size = 9.sp)
        }
    }
}

@Composable
private fun GapLine(label: String, name: String, ms: Int, trend: Float, closingIsGood: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(label, size = 8.sp)
            Text(name.ifEmpty { "—" }, color = TextHi, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            val close = ms in 1..1000
            Big(Fmt.gap(ms), if (close) (if (closingIsGood) Green else Orange) else TextHi, 15.sp)
            if (abs(trend) >= 0.1f) {
                // trend < 0 means the gap is shrinking: good for the car ahead, bad for the one behind
                val shrinking = trend < 0
                val good = if (closingIsGood) shrinking else !shrinking
                Label((if (shrinking) "▼ " else "▲ ") + "%.1fs/lap".format(abs(trend)), if (good) Green else Color(0xFFEF4444), 8.sp)
            }
        }
    }
}
