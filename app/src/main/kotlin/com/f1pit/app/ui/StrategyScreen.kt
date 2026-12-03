package com.f1pit.app.ui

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1pit.core.Frame
import com.f1pit.core.Insights
import com.f1pit.core.Names

/** Strategy and car health: stints, tyre model, pit-stop calculator, weather forecast, damage. */
@Composable
fun StrategyScreen(f: Frame, ins: Insights) {
    Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PitPanel(f, ins)
            TyreModelPanel(ins)
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StintsPanel(f)
            WeatherPanel(f, Modifier.weight(1f))
        }
        Column(Modifier.weight(0.8f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DamagePanel(f, Modifier.weight(1f))
            PenaltyPanel(f)
        }
    }
}

@Composable
private fun PitPanel(f: Frame, ins: Insights) {
    Panel(Modifier.fillMaxWidth(), "Pit stop calculator") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TimeText("PIT LOSS", "%.1f s".format(ins.pitLossS) + if (ins.pitLossLearned) " (learned)" else " (estimate)", Cyan, size = 14.sp)
            TimeText("STOPS DONE", f.p.numPitStops.toString(), TextHi, size = 14.sp)
        }
        val r = ins.rejoin
        Box(Modifier.height(6.dp))
        if (r == null) Label("Rejoin prediction is available in races.")
        else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("If you box now you rejoin ")
                Big("P${r.position}", if (r.carsLost == 0) Green else Yellow, 20.sp)
                if (r.carsLost > 0) Label("  (lose ${r.carsLost})", Orange)
            }
            if (r.aheadName.isNotEmpty()) Label("Behind ${r.aheadName}, ${"%.1f".format(r.aheadGapS)} s", TextHi, 11.sp)
            if (r.behindName.isNotEmpty()) Label("${r.behindName} ${"%.1f".format(r.behindGapS)} s behind you", if (r.behindGapS < 1.5f) Orange else Muted, 11.sp)
            Label("Rivals' own pit stops are not predicted.", Muted, 9.sp, Modifier.padding(top = 3.dp))
        }
        ins.pitGainS?.let {
            Label(
                if (it > 0) "Stopping now is worth about %.1f s over the rest of the race.".format(it) else "Staying out is %.1f s faster than stopping now.".format(-it),
                if (it > 0) Green else Muted, 11.sp, Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun TyreModelPanel(ins: Insights) {
    Panel(Modifier.fillMaxWidth(), "Tyre model (learned this session)") {
        if (ins.degConfidence < 0.35f && ins.wearPerLap <= 0f) {
            Label("Needs a few clean laps on this set to learn how your tyres degrade.")
            return@Panel
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TimeText("PACE LOSS / LAP", "%.3f s".format(ins.degSPerLap), if (ins.degSPerLap > 0.15f) Orange else Green, size = 15.sp)
            TimeText("WEAR / LAP", "%.1f %%".format(ins.wearPerLap), if (ins.wearPerLap > 5f) Orange else Green, size = 15.sp)
            TimeText("TO 70 %", if (ins.lapsToWear70 >= 0) "${ins.lapsToWear70} laps" else "--", Yellow, size = 15.sp)
        }
        Label("Fit quality ${(ins.degConfidence * 100).toInt()} % — fuel burn is removed from lap times before fitting.", Muted, 9.sp, Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun StintsPanel(f: Frame) {
    Panel(Modifier.fillMaxWidth(), "Stints") {
        if (f.stints.isEmpty()) { Label("No stints recorded yet."); return@Panel }
        var start = 1
        f.stints.forEachIndexed { i, s ->
            val end = if (s.endLap in 1..255) s.endLap else f.p.lapNum
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("${i + 1}", Muted, 11.sp, Modifier.width(14.dp))
                Pill(Names.compound(s.visual), compoundColor(s.visual))
                Label("laps $start–$end", TextHi, 11.sp)
                Label("${(end - start + 1).coerceAtLeast(0)} laps", Muted, 10.sp)
            }
            start = end + 1
        }
    }
}

@Composable
private fun WeatherPanel(f: Frame, modifier: Modifier) {
    Panel(modifier.fillMaxWidth(), "Weather") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TimeText("NOW", Names.weather(f.weather), Blue, size = 14.sp)
            TimeText("TRACK", "${f.trackTemp}°C", Orange, size = 14.sp)
            TimeText("AIR", "${f.airTemp}°C", Cyan, size = 14.sp)
        }
        Box(Modifier.height(6.dp))
        if (f.forecast.isEmpty()) Label("No forecast data from the game.")
        Column(Modifier.verticalScroll(rememberScrollState())) {
            f.forecast.forEach { w ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label(if (w.offsetMin == 0) "now" else "+${w.offsetMin} min", Muted, 11.sp, Modifier.width(56.dp))
                    HBar(w.rainPct / 100f, if (w.rainPct >= 50) Blue else Cyan, Modifier.weight(1f), 7.dp)
                    Label("  ${w.rainPct}% rain", if (w.rainPct >= 50) Blue else Muted, 10.sp, Modifier.width(78.dp))
                }
            }
        }
    }
}

@Composable
private fun DamagePanel(f: Frame, modifier: Modifier) {
    val p = f.p
    Panel(modifier.fillMaxWidth(), "Car health") {
        listOf("Front wing L" to p.wingFL, "Front wing R" to p.wingFR, "Rear wing" to p.wingRear, "Floor" to p.floor, "Engine damage" to p.engineDamage, "Engine wear" to p.engineWear).forEach { (n, v) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Label(n, TextHi, 10.sp, Modifier.width(92.dp))
                HBar(v / 100f, if (v > 40) Color(0xFFEF4444) else if (v > 10) Orange else Green, Modifier.weight(1f), 6.dp)
                Label("  $v%", Muted, 10.sp, Modifier.width(40.dp))
            }
        }
        Label("Engine ${p.engineTemp}°C", Muted, 10.sp, Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun PenaltyPanel(f: Frame) {
    val p = f.p
    Panel(Modifier.fillMaxWidth(), "Stewards") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TimeText("TIME", "+${p.penaltiesSec}s", if (p.penaltiesSec > 0) Color(0xFFEF4444) else Muted, size = 14.sp)
            TimeText("WARNINGS", "${p.warnings}", if (p.warnings > 0) Yellow else Muted, size = 14.sp)
        }
        if (p.unservedDriveThrough > 0) Pill("DRIVE-THROUGH TO SERVE", Color(0xFFEF4444), modifier = Modifier.padding(top = 4.dp))
        if (p.unservedStopGo > 0) Pill("STOP-GO TO SERVE", Color(0xFFEF4444), modifier = Modifier.padding(top = 4.dp))
    }
}
