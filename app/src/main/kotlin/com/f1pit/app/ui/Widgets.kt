package com.f1pit.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1pit.app.TracePt
import com.f1pit.core.Tone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// ---------- palette ----------
val Bg = Color(0xFF07090C)
val PanelBg = Color(0xFF11151B)
val PanelEdge = Color(0xFF1F2630)
val Red = Color(0xFFE10600)
val Cyan = Color(0xFF22D3EE)
val Green = Color(0xFF34D399)
val Purple = Color(0xFFC084FC)
val Yellow = Color(0xFFFACC15)
val Orange = Color(0xFFFB923C)
val Blue = Color(0xFF3B82F6)
val Muted = Color(0xFF8A94A3)
val Faint = Color(0xFF2A323D)
val TextHi = Color(0xFFF1F5F9)

val Mono = FontFamily.Monospace

fun toneColor(t: Tone): Color = when (t) {
    Tone.PURPLE -> Purple; Tone.GREEN -> Green; Tone.YELLOW -> Yellow; Tone.NONE -> Muted
}

fun compoundColor(visual: Int): Color = when (visual) {
    16 -> Color(0xFFEF4444); 17 -> Color(0xFFFACC15); 18 -> Color(0xFFF1F5F9); 7 -> Color(0xFF34D399); 8 -> Color(0xFF3B82F6); else -> Muted
}

/** Unified 4-stage wear/damage colour: Green (<20%) -> Yellow (20-44%) -> Orange (45-69%) -> Red (>=70%). */
fun wearColor(pct: Float): Color = when {
    pct < 20f -> Green
    pct < 45f -> Yellow
    pct < 70f -> Orange
    else -> Color(0xFFEF4444)
}

/** Unified 4-stage wear/damage colour for car & PU components. */
fun componentWearColor(pct: Int): Color = wearColor(pct.toFloat())

fun tyreTempColor(c: Int): Color = when {
    c < 70 -> Blue
    c < 85 -> Cyan
    c <= 105 -> Green
    c <= 115 -> Orange
    else -> Color(0xFFEF4444)
}

fun brakeTempColor(c: Int): Color = when {
    c < 250 -> Blue
    c < 400 -> Cyan
    c <= 750 -> Green
    c <= 900 -> Orange
    else -> Color(0xFFEF4444)
}

// ---------- building blocks ----------
@Composable
fun Panel(modifier: Modifier = Modifier, title: String? = null, accent: Color = Color.Transparent, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .background(PanelBg, RoundedCornerShape(10.dp))
            .border(1.dp, if (accent == Color.Transparent) PanelEdge else accent.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(8.dp),
    ) {
        if (title != null) {
            Text(title.uppercase(), color = Muted, fontSize = 9.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.SemiBold)
            Box(Modifier.height(4.dp))
        }
        content()
    }
}

@Composable
fun Label(text: String, color: Color = Muted, size: TextUnit = 10.sp, modifier: Modifier = Modifier, align: TextAlign? = null) {
    Text(text, color = color, fontSize = size, modifier = modifier, textAlign = align, maxLines = 1)
}

@Composable
fun Big(text: String, color: Color = TextHi, size: TextUnit = 28.sp, modifier: Modifier = Modifier, align: TextAlign? = null) {
    Text(text, color = color, fontSize = size, fontFamily = Mono, fontWeight = FontWeight.Bold, modifier = modifier, textAlign = align, maxLines = 1)
}

@Composable
fun Chip(label: String, value: String, color: Color = Cyan, modifier: Modifier = Modifier) {
    Row(
        modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Muted, fontSize = 9.sp)
        Box(Modifier.width(4.dp))
        Text(value, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, maxLines = 1)
    }
}

@Composable
fun Pill(text: String, color: Color, filled: Boolean = true, modifier: Modifier = Modifier) {
    Text(
        text, color = if (filled) Color.Black else color, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = modifier
            .background(if (filled) color else color.copy(alpha = 0.12f), RoundedCornerShape(5.dp))
            .border(1.dp, color, RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** Horizontal fill bar, 0..1. */
@Composable
fun HBar(frac: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    Canvas(modifier.height(height)) {
        drawRoundRect(Faint, Offset.Zero, size, androidx.compose.ui.geometry.CornerRadius(size.height / 2))
        val w = size.width * frac.coerceIn(0f, 1f)
        if (w > 0f) drawRoundRect(color, Offset.Zero, Size(w, size.height), androidx.compose.ui.geometry.CornerRadius(size.height / 2))
    }
}

/** Vertical pedal bar, 0..1, filled from the bottom. */
@Composable
fun PedalBar(value: Float, color: Color, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            drawRoundRect(Faint, Offset.Zero, size, androidx.compose.ui.geometry.CornerRadius(8f))
            val h = size.height * value.coerceIn(0f, 1f)
            drawRoundRect(color, Offset(0f, size.height - h), Size(size.width, h), androidx.compose.ui.geometry.CornerRadius(8f))
            for (i in 1..3) drawLine(Color(0x33000000), Offset(0f, size.height * i / 4f), Offset(size.width, size.height * i / 4f), 2f)
        }
        Box(Modifier.height(3.dp))
        Text("${(value * 100).toInt()}", color = color, fontSize = 11.sp, fontFamily = Mono, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        Text(label, color = Muted, fontSize = 8.sp, maxLines = 1, softWrap = false)
    }
}

/** Engine rev LEDs: 15 lights, green -> red -> blue. */
@Composable
fun RevLeds(pct: Int, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(10.dp)) {
        val n = 15
        val gap = 4f
        val w = (size.width - gap * (n - 1)) / n
        val lit = (pct.coerceIn(0, 100) / 100f * n)
        for (i in 0 until n) {
            val base = when { i < 5 -> Green; i < 10 -> Red; else -> Blue }
            val on = i < lit.toInt() || (pct >= 98)
            drawRoundRect(if (on) base else base.copy(alpha = 0.14f), Offset(i * (w + gap), 0f), Size(w, size.height), androidx.compose.ui.geometry.CornerRadius(4f))
        }
    }
}

/** Delta to the best lap: centred bar, green to the left when faster, red to the right when slower. */
@Composable
fun DeltaBar(deltaMs: Long?, modifier: Modifier = Modifier) {
    val d = deltaMs
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(14.dp)) {
            val mid = size.width / 2f
            drawRoundRect(Faint, Offset.Zero, size, androidx.compose.ui.geometry.CornerRadius(7f))
            if (d != null) {
                val frac = (abs(d) / 1500f).coerceIn(0f, 1f)
                val w = mid * frac
                if (d <= 0) drawRect(Green, Offset(mid - w, 0f), Size(w, size.height))
                else drawRect(Color(0xFFEF4444), Offset(mid, 0f), Size(w, size.height))
            }
            drawLine(Color.White, Offset(mid, 0f), Offset(mid, size.height), 3f)
        }
    }
}

// ---------- steering wheel ----------
/**
 * Realistic modern F1 butterfly yoke steering wheel with dynamic shift LEDs, integrated
 * digital telemetry OLED, ergonomic grips, rotary controls, and spring-smoothed steering rotation.
 */
@Composable
fun SteeringWheel(
    steer: () -> Float, gear: Int, speedKph: Int, rpmPct: Int, drs: Boolean, rotationDeg: Float,
    modifier: Modifier = Modifier,
) {
    var angle by remember { mutableFloatStateOf(0f) }      // normalised -1..1 (smoothed)
    var vel by remember { mutableFloatStateOf(0f) }
    val getSteer by rememberUpdatedState(steer)

    LaunchedEffect(Unit) {
        var last = 0L
        val k = 320f       // stiffness
        val c = 2f * 0.62f * kotlin.math.sqrt(k)   // damping ratio ~0.62: quick, with a little overshoot
        while (true) {
            androidx.compose.runtime.withFrameNanos { t ->
                if (last != 0L) {
                    var dt = ((t - last) / 1_000_000_000f).coerceAtMost(0.05f)
                    val target = getSteer().coerceIn(-1f, 1f)
                    // semi-implicit Euler with sub-steps keeps the spring stable on long frames
                    while (dt > 0f) {
                        val h = min(dt, 0.004f)
                        val a = k * (target - angle) - c * vel
                        vel += a * h
                        angle += vel * h
                        dt -= h
                    }
                }
                last = t
            }
        }
    }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val rDp = min(maxWidth.value / 2.22f, maxHeight.value / 1.74f).coerceAtLeast(36f)
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f; val cy = size.height * 0.53f
            val r = min(size.width / 2.22f, size.height / 1.74f)
            val ang = angle * (rotationDeg / 2f)

            // Fixed top steering angle guide arc and zero-marker
            drawArc(
                color = Color(0x28FFFFFF),
                startAngle = -155f,
                sweepAngle = 130f,
                useCenter = false,
                topLeft = Offset(cx - r * 0.86f, cy - r * 0.86f),
                size = Size(r * 1.72f, r * 1.72f),
                style = Stroke(2f, cap = StrokeCap.Round)
            )
            // Center top 0° index mark
            drawLine(Color(0xFFE2E8F0), Offset(cx, cy - r * 0.90f), Offset(cx, cy - r * 0.78f), 3f)

            rotate(ang, Offset(cx, cy)) {
                // Carbon composite F1 butterfly yoke body
                val body = Path().apply {
                    // Top bridge
                    moveTo(cx - r * 0.82f, cy - r * 0.62f)
                    cubicTo(cx - r * 0.35f, cy - r * 0.76f, cx + r * 0.35f, cy - r * 0.76f, cx + r * 0.82f, cy - r * 0.62f)
                    // Right upper horn & grip anchor
                    lineTo(cx + r * 0.96f, cy - r * 0.45f)
                    lineTo(cx + r * 0.98f, cy + r * 0.32f)
                    lineTo(cx + r * 0.82f, cy + r * 0.62f)
                    // Right lower wing
                    lineTo(cx + r * 0.45f, cy + r * 0.66f)
                    // Bottom cutout
                    cubicTo(cx + r * 0.22f, cy + r * 0.52f, cx - r * 0.22f, cy + r * 0.52f, cx - r * 0.45f, cy + r * 0.66f)
                    // Left lower wing
                    lineTo(cx - r * 0.82f, cy + r * 0.62f)
                    lineTo(cx - r * 0.98f, cy + r * 0.32f)
                    lineTo(cx - r * 0.96f, cy - r * 0.45f)
                    close()
                }

                // Carbon shadow and outer chassis
                drawPath(body, Color(0xFF0F1318))
                drawPath(body, Color(0xFF1E252E), style = Stroke(r * 0.04f, cap = StrokeCap.Round))

                // Left & right ergonomic Alcantara grips
                val leftGrip = Path().apply {
                    moveTo(cx - r * 0.98f, cy - r * 0.42f)
                    cubicTo(cx - r * 1.08f, cy - r * 0.15f, cx - r * 1.08f, cy + r * 0.15f, cx - r * 0.88f, cy + r * 0.52f)
                    lineTo(cx - r * 0.72f, cy + r * 0.42f)
                    cubicTo(cx - r * 0.84f, cy + r * 0.15f, cx - r * 0.84f, cy - r * 0.15f, cx - r * 0.76f, cy - r * 0.35f)
                    close()
                }
                val rightGrip = Path().apply {
                    moveTo(cx + r * 0.98f, cy - r * 0.42f)
                    cubicTo(cx + r * 1.08f, cy - r * 0.15f, cx + r * 1.08f, cy + r * 0.15f, cx + r * 0.88f, cy + r * 0.52f)
                    lineTo(cx + r * 0.72f, cy + r * 0.42f)
                    cubicTo(cx + r * 0.84f, cy + r * 0.15f, cx + r * 0.84f, cy - r * 0.15f, cx + r * 0.76f, cy - r * 0.35f)
                    close()
                }
                drawPath(leftGrip, Color(0xFF252D37))
                drawPath(rightGrip, Color(0xFF252D37))
                drawPath(leftGrip, Color(0xFF13181F), style = Stroke(2f))
                drawPath(rightGrip, Color(0xFF13181F), style = Stroke(2f))

                // 15 Curved Rev LEDs (5 Green, 5 Red, 5 Purple/Blue)
                val nLeds = 15
                val litCount = (rpmPct.coerceIn(0, 100) / 100f * nLeds).toInt()
                val isLimiterStrobe = rpmPct >= 98
                for (i in 0 until nLeds) {
                    val t = (i - (nLeds - 1) / 2f) / ((nLeds - 1) / 2f)
                    val lx = cx + t * r * 0.54f
                    val ly = cy - r * 0.56f - (1f - t * t) * r * 0.08f
                    val ledCol = when {
                        i < 5 -> Color(0xFF10B981)   // Green
                        i < 10 -> Color(0xFFEF4444)  // Red
                        else -> Color(0xFF8B5CF6)    // Purple / Shift Blue
                    }
                    val isLit = (i < litCount) || isLimiterStrobe
                    val alpha = if (isLit) 1f else 0.14f
                    drawCircle(ledCol.copy(alpha = alpha), r * 0.036f, Offset(lx, ly))
                    if (isLit) {
                        drawCircle(Color.White.copy(alpha = 0.7f), r * 0.015f, Offset(lx, ly))
                    }
                }

                // Center OLED Telemetry Screen Bezel (kept cleanly between LEDs and lower rotaries)
                val dw = r * 0.94f; val dh = r * 0.62f
                val dx = cx - dw / 2f; val dy = cy - r * 0.40f
                drawRoundRect(Color(0xFF040608), Offset(dx, dy), Size(dw, dh), androidx.compose.ui.geometry.CornerRadius(10f))
                drawRoundRect(
                    if (drs) Color(0xFF10B981) else Color(0xFF334155),
                    Offset(dx, dy), Size(dw, dh),
                    androidx.compose.ui.geometry.CornerRadius(10f),
                    style = Stroke(2f)
                )

                // Rotary Dials & Cockpit Buttons
                // Left thumb controls
                drawCircle(Color(0xFFEF4444), r * 0.048f, Offset(cx - r * 0.64f, cy - r * 0.28f)) // Radio / Pit
                drawCircle(Color(0xFF3B82F6), r * 0.048f, Offset(cx - r * 0.66f, cy + r * 0.02f))
                drawCircle(Color(0xFFF59E0B), r * 0.055f, Offset(cx - r * 0.44f, cy + r * 0.39f)) // Rotary 1
                // Right thumb controls
                drawCircle(Color(0xFF10B981), r * 0.048f, Offset(cx + r * 0.64f, cy - r * 0.28f)) // Overtake / DRS
                drawCircle(Color(0xFF8B5CF6), r * 0.048f, Offset(cx + r * 0.66f, cy + r * 0.02f))
                drawCircle(Color(0xFF06B6D4), r * 0.055f, Offset(cx + r * 0.44f, cy + r * 0.39f)) // Rotary 2
            }
        }

        // Gear & Speed readouts scaled proportionally to stay inside the center OLED display
        val gearSp = (rDp * 0.34f).coerceIn(14f, 34f)
        val speedSp = (rDp * 0.125f).coerceIn(7.5f, 13f)
        val drsSp = (rDp * 0.09f).coerceIn(6.5f, 10f)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.offset(y = (maxHeight.value * 0.03f - rDp * 0.09f).dp),
        ) {
            if (drs) {
                Text(
                    "DRS",
                    color = Green,
                    fontSize = drsSp.sp,
                    lineHeight = (drsSp * 1.05f).sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = Mono,
                    maxLines = 1,
                )
            }
            Text(
                gearText(gear),
                color = when (gear) {
                    0 -> Yellow
                    -1 -> Red
                    else -> Color.White
                },
                fontSize = gearSp.sp,
                lineHeight = (gearSp * 1.02f).sp,
                fontWeight = FontWeight.Black,
                fontFamily = Mono,
                maxLines = 1,
            )
            Text(
                "$speedKph KM/H",
                color = Cyan,
                fontSize = speedSp.sp,
                lineHeight = (speedSp * 1.1f).sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Mono,
                maxLines = 1,
            )
        }
    }
}

fun gearText(g: Int): String = when { g < 0 -> "R"; g == 0 -> "N"; else -> g.toString() }

// ---------- Motorsport Friction-Circle G-Force Meter ----------
/**
 * Modern circular G-force friction circle with dynamic vector pointer, cardinal axis labels
 * (BRK/ACC/L/R), gradient cursor puck, concentric 1G-5G rings, and motion trail.
 */
@Composable
fun GBall(gLat: Float, gLong: Float, modifier: Modifier = Modifier, maxG: Float = 5f) {
    val trail = remember { ArrayList<Offset>() }
    var peakG by remember { mutableFloatStateOf(0f) }

    val total = kotlin.math.hypot(gLat, gLong)
    SideEffect {
        trail.add(Offset(gLat, gLong))
        while (trail.size > 35) trail.removeAt(0)
        if (total > peakG) peakG = total
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = min(size.width, size.height)
            val cx = size.width / 2f; val cy = size.height / 2f
            val r = (s / 2f) - 10f

            // Dial background
            drawCircle(Color(0xFF090C10), r + 6f, Offset(cx, cy))
            drawCircle(Color(0xFF1E252E), r + 6f, Offset(cx, cy), style = Stroke(1.5f))

            // 1G through 5G concentric rings
            for (k in 1..5) {
                val ringR = r * (k / maxG)
                val isMajor = (k == 2 || k == 4)
                drawCircle(
                    color = if (isMajor) Color(0x33FFFFFF) else Color(0x18FFFFFF),
                    radius = ringR,
                    center = Offset(cx, cy),
                    style = Stroke(if (isMajor) 1.5f else 1f)
                )
            }

            // Crosshair axes (Brake / Accel / Lateral)
            drawLine(Color(0x28FFFFFF), Offset(cx - r, cy), Offset(cx + r, cy), 1f)
            drawLine(Color(0x28FFFFFF), Offset(cx, cy - r), Offset(cx, cy + r), 1f)

            fun pos(o: Offset): Offset {
                val px = cx + (o.x / maxG).coerceIn(-1.05f, 1.05f) * r
                val py = cy - (o.y / maxG).coerceIn(-1.05f, 1.05f) * r
                return Offset(px, py)
            }

            // Historical comet trail (friction circle utilization envelope)
            trail.forEachIndexed { i, o ->
                val alpha = (0.05f + 0.35f * i / trail.size)
                drawCircle(Cyan.copy(alpha = alpha), 2f + i * 0.08f, pos(o))
            }

            val targetPt = pos(Offset(gLat, gLong))

            // Vector pointer from origin to current G position
            val gColor = when {
                total > 3.5f -> Red
                total > 2.0f -> Orange
                else -> Cyan
            }
            drawLine(
                color = gColor.copy(alpha = 0.65f),
                start = Offset(cx, cy),
                end = targetPt,
                strokeWidth = 2.5f,
                cap = StrokeCap.Round
            )

            // Dynamic G-force cursor puck
            drawCircle(gColor.copy(alpha = 0.35f), 12f, targetPt)
            drawCircle(gColor, 6f, targetPt)
            drawCircle(Color.White, 2.5f, targetPt)

            // Origin center hub
            drawCircle(Color(0xFF334155), 3f, Offset(cx, cy))
        }

        // Cardinal text overlays (BRK, ACC, L, R) & Live Digital Readout
        Box(Modifier.fillMaxSize().padding(2.dp)) {
            Text(
                "BRK",
                color = Muted,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Mono,
                modifier = Modifier.align(Alignment.TopCenter)
            )
            Text(
                "ACC",
                color = Muted,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Mono,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
            Text(
                "L",
                color = Muted,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Mono,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 2.dp)
            )
            Text(
                "R",
                color = Muted,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Mono,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 2.dp)
            )
            // Digital G readout
            Text(
                "%.1fG".format(total),
                color = when {
                    total > 3.5f -> Red
                    total > 2.0f -> Orange
                    else -> Cyan
                },
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Mono,
                modifier = Modifier.align(Alignment.TopStart).padding(2.dp)
            )
        }
    }
}

// ---------- tyres ----------
/** One tyre: wear fill, surface/inner temperature, pressure and brake temperature. */
@Composable
fun TyreCell(
    name: String, wear: Float, surface: Int, inner: Int, pressure: Float, brakeTemp: Int,
    slip: Float, modifier: Modifier = Modifier,
) {
    Column(
        modifier.background(Color(0xFF0D1117), RoundedCornerShape(8.dp)).border(1.dp, PanelEdge, RoundedCornerShape(8.dp)).padding(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(name, color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text("${wear.toInt()}%", color = wearColor(wear), fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        HBar((wear / 100f), wearColor(wear), Modifier.fillMaxWidth().padding(vertical = 2.dp), 5.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$surface°", color = tyreTempColor(surface), fontFamily = Mono, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text("in $inner°", color = Muted, fontFamily = Mono, fontSize = 9.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("%.1f psi".format(pressure), color = Muted, fontFamily = Mono, fontSize = 9.sp)
            Text("B $brakeTemp°", color = brakeTempColor(brakeTemp), fontFamily = Mono, fontSize = 9.sp)
        }
        if (abs(slip) > 0.25f) Text(if (slip < 0) "LOCKING" else "SPINNING", color = Red, fontSize = 8.sp, fontWeight = FontWeight.Bold)
    }
}

// ---------- traces ----------
@Composable
fun TraceChart(points: List<TracePt>, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawRoundRect(Color(0xFF0D1117), Offset.Zero, size, androidx.compose.ui.geometry.CornerRadius(8f))
        for (i in 1..3) drawLine(Faint, Offset(0f, size.height * i / 4f), Offset(size.width, size.height * i / 4f), 1f)
        if (points.size < 2) return@Canvas
        val dx = size.width / 149f
        fun line(sel: (TracePt) -> Float, col: Color) {
            val p = Path()
            points.forEachIndexed { i, pt ->
                val x = (150 - points.size + i) * dx
                val y = size.height - sel(pt).coerceIn(0f, 1f) * size.height
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            drawPath(p, col, style = Stroke(3f, cap = StrokeCap.Round))
        }
        line({ it.brk }, Color(0xFFEF4444))
        line({ it.thr }, Green)
    }
}

/** Speed vs distance for two laps (the best lap and the last one), with the corners marked. */
@Composable
fun SpeedOverlay(best: FloatArray?, last: FloatArray?, cornerBins: List<Int>, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawRoundRect(Color(0xFF0D1117), Offset.Zero, size, androidx.compose.ui.geometry.CornerRadius(8f))
        val n = max(best?.size ?: 0, last?.size ?: 0)
        if (n < 3) return@Canvas
        for (i in 1..3) drawLine(Faint, Offset(0f, size.height * i / 4f), Offset(size.width, size.height * i / 4f), 1f)
        cornerBins.forEachIndexed { _, b -> val x = size.width * b / n.toFloat(); drawLine(Faint, Offset(x, 0f), Offset(x, size.height), 1f) }
        fun draw(a: FloatArray?, col: Color, w: Float) {
            if (a == null) return
            val p = Path(); var started = false
            for (i in a.indices) {
                val v = a[i]; if (v.isNaN()) continue
                val x = size.width * i / n.toFloat(); val y = size.height - (v / 360f).coerceIn(0f, 1f) * size.height
                if (!started) { p.moveTo(x, y); started = true } else p.lineTo(x, y)
            }
            drawPath(p, col, style = Stroke(w))
        }
        draw(best, Purple, 3f)
        draw(last, Cyan, 3f)
    }
}

// ---------- misc ----------
@Composable
fun TimeText(label: String, value: String, color: Color = TextHi, modifier: Modifier = Modifier, size: TextUnit = 18.sp) {
    Column(modifier) {
        Text(label, color = Muted, fontSize = 9.sp)
        Text(value, color = color, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = size, maxLines = 1)
    }
}

@Composable
fun SectorBox(n: Int, ms: Int, tone: Tone, active: Boolean, modifier: Modifier = Modifier) {
    val c = toneColor(tone)
    Column(
        modifier.background(c.copy(alpha = if (tone == Tone.NONE) 0.05f else 0.16f), RoundedCornerShape(6.dp))
            .border(if (active) 2.dp else 1.dp, if (active) TextHi else c.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("S$n", color = Muted, fontSize = 8.sp)
        Text(if (ms > 0) "%.3f".format(ms / 1000f) else "--.---", color = c, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
    }
}
