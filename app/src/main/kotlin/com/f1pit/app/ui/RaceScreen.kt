package com.f1pit.app.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1pit.core.Fmt
import com.f1pit.core.Frame
import com.f1pit.core.Names
import com.f1pit.core.Row as CarRow
import com.f1pit.core.TrackMaps
import kotlin.math.hypot
import kotlin.math.min

private val CUSTOM_TEAM_IDS = setOf(41, 104, 129, 142, 154, 155)

private val teamPalette = listOf(
    Color(0xFF27F4D2), Color(0xFFE8002D), Color(0xFF1E41FF), Color(0xFF2270FF), Color(0xFF229971),
    Color(0xFFFF87BC), Color(0xFF6692FF), Color(0xFFDEE1E2), Color(0xFFFF8000), Color(0xFF52E252),
    Color(0xFFFF2D00), Color(0xFFCBD5E1),
)

/** Official F1 2024 / 2025 / 2026 team colours (Red Bull = Dark Blue, Mercedes = Cyan, etc.). */
fun teamColor(team: Int): Color = when (team) {
    // 2025 (0..9) & 2024 (185..194)
    0, 185, 476 -> Color(0xFF27F4D2) // Mercedes (Cyan)
    1, 186, 477 -> Color(0xFFE8002D) // Ferrari (Red)
    2, 187, 478 -> Color(0xFF1E41FF) // Oracle Red Bull Racing (Dark Blue)
    3, 188, 479 -> Color(0xFF2270FF) // Williams (Royal Blue)
    4, 189 -> Color(0xFF229971)      // Aston Martin
    480 -> Color(0xFF006F62)         // Aston Martin 2026
    5, 190, 481 -> Color(0xFFFF87BC) // Alpine (Pink)
    6, 191, 482 -> Color(0xFF6692FF) // Racing Bulls / VCARB
    7, 192, 483 -> Color(0xFFDEE1E2) // Haas (White/Silver)
    8, 193, 484 -> Color(0xFFFF8000) // McLaren (Papaya Orange)
    9, 194 -> Color(0xFF52E252)      // Kick Sauber (Neon Green)
    485 -> Color(0xFFFF2D00)         // Audi 2026 (Red/Orange)
    486 -> Color(0xFFCBD5E1)         // Cadillac 2026 (Silver)
    in CUSTOM_TEAM_IDS -> Color(0xFF10B981)
    else -> teamPalette[Math.floorMod(team, teamPalette.size)]
}

/**
 * Resolves the colour for any car on the timing tower & track map:
 *  - Custom / My Team cars (player & teammate via `myTeam` or custom team ID) use [customTeamColor]
 *    if selected, or the live UDP primary livery colour (`liveryColorRgb`), or bright emerald.
 *  - Standard F1 teams use their official colours (Red Bull Dark Blue, Mercedes Cyan, etc.).
 *  - Any unknown / career custom team ID with a UDP livery colour uses `liveryColorRgb`.
 */
fun effectiveTeamColor(row: CarRow, playerRow: CarRow?, customTeamColor: Int): Color {
    val isCustomTeam = row.myTeam ||
        (playerRow?.myTeam == true && row.team == playerRow.team) ||
        row.team in CUSTOM_TEAM_IDS
    if (isCustomTeam) {
        if (customTeamColor != 0) return Color(customTeamColor)
        val rgb = if (row.liveryColorRgb != 0) row.liveryColorRgb else (playerRow?.liveryColorRgb ?: 0)
        if (rgb != 0) {
            val r = (rgb ushr 16) and 0xFF
            val g = (rgb ushr 8) and 0xFF
            val b = rgb and 0xFF
            if (r + g + b >= 60) return Color(rgb)
        }
        return Color(0xFF10B981)
    }
    if (row.team !in 0..9 && row.team !in 185..194 && row.team !in 476..486 && row.liveryColorRgb != 0) {
        val r = (row.liveryColorRgb ushr 16) and 0xFF
        val g = (row.liveryColorRgb ushr 8) and 0xFF
        val b = row.liveryColorRgb and 0xFF
        if (r + g + b >= 60) return Color(row.liveryColorRgb)
    }
    return teamColor(row.team)
}

/**
 * "Race control" view: broadcast-style timing tower plus a live 2D map of every car on track.
 * Uses preloaded full circuit layouts immediately before Lap 1.
 */
@Composable
fun RaceScreen(f: Frame, shape: List<Offset>, customTeamColor: Int = 0) {
    val playerRow = f.rows.firstOrNull { it.isPlayer }
    Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tower(f, playerRow, customTeamColor, Modifier.width(330.dp).fillMaxHeight())
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RaceHeader(f)
            Panel(Modifier.weight(1f).fillMaxWidth()) {
                TrackMap(f, shape, playerRow, customTeamColor, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun RaceHeader(f: Frame) {
    Row(
        Modifier.fillMaxWidth().background(PanelBg, RoundedCornerShape(8.dp)).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(Names.track(f.trackId), color = TextHi, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Label(f.sessionLabel + if (f.totalLaps > 0 && f.isRace) "  ·  lap ${f.p.lapNum}/${f.totalLaps}" else "")
        }
        Box(Modifier.weight(1f))
        when (f.safetyCar) { 1 -> Pill("SAFETY CAR", Yellow); 2 -> Pill("VIRTUAL SAFETY CAR", Yellow) }
        Chip("TRACK", "${f.trackTemp}°", Orange)
        Chip("AIR", "${f.airTemp}°", Cyan)
        Chip("WEATHER", Names.weather(f.weather), Blue)
        val best = f.rows.filter { it.bestLapMs > 0 }.minByOrNull { it.bestLapMs }
        if (best != null) {
            val bName = Names.fullDriverName(best.fullName.ifBlank { best.name })
            Chip("FASTEST", "$bName ${Fmt.lap(best.bestLapMs)}", Purple)
        }
    }
}

@Composable
private fun Tower(f: Frame, playerRow: CarRow?, customTeamColor: Int, modifier: Modifier) {
    val fastest = f.rows.filter { it.bestLapMs > 0 }.minOfOrNull { it.bestLapMs } ?: 0L
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(PanelBg).padding(6.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 3.dp)) {
            Label("POS", modifier = Modifier.width(34.dp)); Label("DRIVER", modifier = Modifier.weight(1f))
            Label("TYRE", modifier = Modifier.width(52.dp)); Label("INT", modifier = Modifier.width(62.dp), align = TextAlign.End)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(f.rows.sortedBy { it.position }, key = { it.idx }) { r ->
                TowerRow(r, fastest, effectiveTeamColor(r, playerRow, customTeamColor))
            }
        }
    }
}

@Composable
private fun TowerRow(r: CarRow, fastest: Long, barCol: Color) {
    val bg = if (r.isPlayer) Color(0xFF2A1A1C) else Color(0xFF0D1117)
    val displayName = Names.fullDriverName(r.fullName.ifBlank { r.name })
    Row(
        Modifier.fillMaxWidth().background(bg, RoundedCornerShape(5.dp)).padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${r.position}", color = if (r.isPlayer) Yellow else TextHi, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.width(24.dp))
        Box(Modifier.width(3.dp).height(16.dp).background(barCol))
        Column(Modifier.weight(1f).padding(start = 6.dp)) {
            Text(displayName, color = if (r.isPlayer) Yellow else TextHi, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, maxLines = 1)
            val last = r.lastLapMs
            val c = when { last <= 0 -> Muted; fastest > 0 && last <= fastest -> Purple; else -> Muted }
            Text(Fmt.lap(last), color = c, fontFamily = Mono, fontSize = 9.sp, maxLines = 1)
        }
        Row(Modifier.width(52.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Names.compound(r.compound), color = compoundColor(r.compound), fontWeight = FontWeight.Bold, fontSize = 11.sp)
            Text(" ${r.tyreAge}", color = Muted, fontFamily = Mono, fontSize = 10.sp)
            if (r.pitStops > 0) Text(" ·${r.pitStops}", color = Cyan, fontSize = 10.sp)
        }
        Box(Modifier.width(62.dp)) {
            when {
                r.resultStatus in 4..7 -> Text("OUT", color = Color(0xFFEF4444), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
                r.pitStatus != 0 -> Text("PIT", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
                else -> Text(
                    if (r.position == 1) "LEAD" else Fmt.gap(r.gapAheadMs),
                    color = if (r.gapAheadMs in 1..1000) Green else TextHi, fontFamily = Mono, fontSize = 11.sp,
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun TrackMap(f: Frame, shape: List<Offset>, playerRow: CarRow?, customTeamColor: Int, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val label = TextStyle(color = TextHi, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    val preloaded = TrackMaps.forTrack(f.trackId)

    Canvas(modifier) {
        val pts = when {
            preloaded != null -> List(preloaded.xs.size) { i -> Offset(preloaded.xs[i], preloaded.zs[i]) }
            shape.size > 20 -> shape
            else -> f.rows.map { Offset(it.x, it.z) }
        }
        if (pts.isEmpty()) return@Canvas
        val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
        val minZ = pts.minOf { it.y }; val maxZ = pts.maxOf { it.y }
        val w = (maxX - minX).coerceAtLeast(50f); val h = (maxZ - minZ).coerceAtLeast(50f)
        val pad = 32f
        val sc = min((size.width - 2 * pad) / w, (size.height - 2 * pad) / h)
        val ox = (size.width - w * sc) / 2f; val oy = (size.height - h * sc) / 2f
        fun map(x: Float, z: Float) = Offset(ox + (x - minX) * sc, oy + (z - minZ) * sc)

        if (pts.size > 20) {
            val path = Path()
            pts.forEachIndexed { i, o -> val m = map(o.x, o.y); if (i == 0) path.moveTo(m.x, m.y) else path.lineTo(m.x, m.y) }
            path.close()
            drawPath(path, Color(0xFF0A0D12), style = Stroke(24f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, Color(0xFF2C3544), style = Stroke(15f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, Color(0xFF3E4A5E), style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))

            // Start / Finish line bar perpendicular to track direction at index 0
            val s0 = map(pts[0].x, pts[0].y)
            val s1 = map(pts[1].x, pts[1].y)
            val dx = s1.x - s0.x
            val dy = s1.y - s0.y
            val len = hypot(dx, dy).coerceAtLeast(1f)
            val nx = -dy / len * 11f
            val ny = dx / len * 11f
            drawLine(Color.White, Offset(s0.x - nx, s0.y - ny), Offset(s0.x + nx, s0.y + ny), 4f, cap = StrokeCap.Round)
        }

        // Cars: others first, the player on top
        for (r in f.rows.sortedBy { if (it.isPlayer) 1 else 0 }) {
            val (wx, wz) = if (preloaded != null) {
                if (preloaded.inWorldBounds(r.x, r.z)) {
                    r.x to r.z
                } else {
                    val trackLen = if (f.trackLength > 0) f.trackLength.toFloat() else preloaded.totalLen
                    val frac = if (trackLen > 1f) r.lapDistance / trackLen else 0f
                    preloaded.projectAtFraction(frac)
                }
            } else {
                r.x to r.z
            }
            val m = map(wx, wz)
            val col = effectiveTeamColor(r, playerRow, customTeamColor)
            if (r.isPlayer) drawCircle(Yellow, 15f, m, style = Stroke(3f))
            drawCircle(if (r.pitStatus != 0) col.copy(alpha = 0.40f) else col, if (r.isPlayer) 9f else 7f, m)
            drawText(measurer, r.name, Offset(m.x + 10f, m.y - 18f), label)
        }
    }
}
