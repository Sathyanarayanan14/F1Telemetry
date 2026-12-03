package com.f1pit.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1pit.core.Cause
import com.f1pit.core.Fmt
import com.f1pit.core.Frame
import com.f1pit.core.Insights
import com.f1pit.core.Tone
import com.f1pit.core.toneOf
import kotlin.math.abs

/** Lap-by-lap analysis: timing sheet, speed trace against the best lap, corner report and driving skills. */
@Composable
fun PaceScreen(f: Frame, ins: Insights, best: FloatArray?, last: FloatArray?) {
    Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(0.38f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LapTable(f, Modifier.weight(1f))
            Panel(Modifier.fillMaxWidth(), "Theoretical best") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TimeText("BEST", Fmt.lap(f.bests.myLap), Green, size = 15.sp)
                    TimeText("OPTIMAL", Fmt.lap(f.bests.optimal), Purple, size = 15.sp)
                    val gap = if (f.bests.optimal > 0 && f.bests.myLap > 0) f.bests.myLap - f.bests.optimal else 0L
                    TimeText("LEFT ON TABLE", if (gap > 0) "%.3f".format(gap / 1000f) else "--", Orange, size = 15.sp)
                }
            }
        }
        Column(Modifier.weight(0.62f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Panel(Modifier.weight(0.42f).fillMaxWidth(), "Speed · best lap (purple) vs last lap (cyan)") {
                SpeedOverlay(best, last, ins.corners.map { it.apexBin }, Modifier.fillMaxSize())
            }
            Row(Modifier.weight(0.58f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CornerTable(ins, Modifier.weight(0.6f).fillMaxHeight())
                SkillsPanel(ins, Modifier.weight(0.4f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun LapTable(f: Frame, modifier: Modifier) {
    Panel(modifier.fillMaxWidth(), "Laps") {
        Row(Modifier.fillMaxWidth()) {
            Label("LAP", modifier = Modifier.width(30.dp)); Label("TIME", modifier = Modifier.weight(1.3f))
            Label("S1", modifier = Modifier.weight(1f)); Label("S2", modifier = Modifier.weight(1f)); Label("S3", modifier = Modifier.weight(1f))
        }
        if (f.laps.isEmpty()) Label("Complete a lap to see your times here.", modifier = Modifier.padding(top = 8.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            items(f.laps.reversed(), key = { it.lap }) { l ->
                val lapTone = when {
                    !l.valid -> Tone.NONE
                    f.bests.allLap > 0 && l.ms <= f.bests.allLap -> Tone.PURPLE
                    f.bests.myLap > 0 && l.ms <= f.bests.myLap -> Tone.GREEN
                    else -> Tone.YELLOW
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(l.lap.toString(), color = Muted, fontFamily = Mono, fontSize = 11.sp, modifier = Modifier.width(30.dp))
                    Text(Fmt.lap(l.ms), color = if (l.valid) toneColor(lapTone) else Color(0xFFEF4444), fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(1.3f))
                    SecCell(l.s1, toneOf(l.s1, f.bests.myS1, f.bests.allS1), Modifier.weight(1f))
                    SecCell(l.s2, toneOf(l.s2, f.bests.myS2, f.bests.allS2), Modifier.weight(1f))
                    SecCell(l.s3, toneOf(l.s3, f.bests.myS3, f.bests.allS3), Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SecCell(ms: Int, tone: Tone, modifier: Modifier) {
    Text(Fmt.sector(ms), color = toneColor(tone), fontFamily = Mono, fontSize = 10.sp, modifier = modifier, maxLines = 1)
}

private fun causeText(c: Cause) = when (c) {
    Cause.BRAKED_EARLY -> "braked early"
    Cause.BRAKED_LATE -> "braked late"
    Cause.SLOW_APEX -> "slow apex"
    Cause.LATE_THROTTLE -> "late on throttle"
    Cause.CLEAN -> "clean"
}

@Composable
private fun CornerTable(ins: Insights, modifier: Modifier) {
    val rep = ins.lastReport
    Panel(modifier, "Corners · last lap vs best") {
        if (rep == null || rep.corners.isEmpty()) {
            Label("Two clean laps are needed before corners can be compared.")
            return@Panel
        }
        Row(Modifier.fillMaxWidth()) {
            Label("TURN", modifier = Modifier.width(44.dp)); Label("TIME", modifier = Modifier.width(52.dp))
            Label("BRAKE", modifier = Modifier.width(52.dp)); Label("APEX", modifier = Modifier.width(48.dp)); Label("CAUSE", modifier = Modifier.weight(1f))
        }
        LazyColumn(Modifier.weight(1f)) {
            items(rep.corners.sortedByDescending { it.lossS }, key = { it.corner.idx }) { s ->
                val loss = s.lossS
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text("T${s.corner.idx}", color = TextHi, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.width(44.dp))
                    Text("%+.2f".format(loss), color = if (loss > 0.08f) Color(0xFFEF4444) else if (loss < -0.03f) Green else Muted, fontFamily = Mono, fontSize = 11.sp, modifier = Modifier.width(52.dp))
                    Text(if (s.brakeM < 0) "-" else "%+dm".format(s.dBrakeM), color = if (abs(s.dBrakeM) >= 8) Orange else Muted, fontFamily = Mono, fontSize = 11.sp, modifier = Modifier.width(52.dp))
                    Text("%+d".format(s.dMinKph), color = if (s.dMinKph <= -4) Orange else Muted, fontFamily = Mono, fontSize = 11.sp, modifier = Modifier.width(48.dp))
                    Text(causeText(s.cause), color = if (s.cause == Cause.CLEAN) Muted else Yellow, fontSize = 10.sp, modifier = Modifier.weight(1f), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SkillsPanel(ins: Insights, modifier: Modifier) {
    Panel(modifier, "Driving profile") {
        if (ins.skills.isEmpty()) { Label("Builds up over the first few laps."); return@Panel }
        ins.skills.forEach { s ->
            val c = when { s.score >= 80 -> Green; s.score >= 60 -> Yellow; else -> Orange }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Label(s.label, TextHi, 10.sp)
                Label("${s.score}" + (if (s.trend > 0) " ▲" else if (s.trend < 0) " ▼" else ""), c, 10.sp)
            }
            HBar(s.score / 100f, c, Modifier.fillMaxWidth().padding(bottom = 4.dp), 5.dp)
        }
        ins.focus?.let { Label("Focus: ${it.label}", Orange, 10.sp, Modifier.padding(top = 2.dp)) }
        if (ins.brakeScatterM >= 0) Label("Brake-point scatter ±${ins.brakeScatterM} m", Muted, 9.sp)
    }
}
