package com.f1pit.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1pit.core.FL
import com.f1pit.core.FR
import com.f1pit.core.Frame
import com.f1pit.core.Player
import com.f1pit.core.RL
import com.f1pit.core.RR
import kotlin.math.max
import kotlin.math.min

@Composable
fun DamageScreen(f: Frame) {
    val p = f.p
    val is2026 = f.is2026

    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DamageHeader(f, is2026)
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Left: F1-style VEHICLE DAMAGE HUD (wireframe car + 5 right-side status icons + bottom LF/RF/LR/RR)
            VehicleDamageHud(p, is2026, Modifier.weight(0.36f).fillMaxHeight())

            // Middle: Body, Aero & Brakes
            Panel(
                Modifier.weight(0.32f).fillMaxHeight(),
                title = "Body, Aero & Brakes",
            ) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    WearRow("Front Wing Left", p.wingFL)
                    WearRow("Front Wing Right", p.wingFR)
                    WearRow("Rear Wing", p.wingRear)
                    WearRow("Underfloor", p.floor)
                    WearRow("Diffuser", p.diffuser)
                    WearRow("Sidepods", p.sidepod)

                    Box(Modifier.height(2.dp))
                    StatusRow(
                        label = if (is2026) "Active Aero System" else "DRS Rear Flap",
                        fault = p.drsFault,
                    )

                    Box(Modifier.height(2.dp))
                    Label("BRAKE DAMAGE & TEMP", Muted, 9.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        CornerMiniCard("LF", p.brakesDamage.getOrElse(FL) { 0 }, "${p.brakeTemp.getOrElse(FL) { 0 }}°", Modifier.weight(1f))
                        CornerMiniCard("RF", p.brakesDamage.getOrElse(FR) { 0 }, "${p.brakeTemp.getOrElse(FR) { 0 }}°", Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        CornerMiniCard("LR", p.brakesDamage.getOrElse(RL) { 0 }, "${p.brakeTemp.getOrElse(RL) { 0 }}°", Modifier.weight(1f))
                        CornerMiniCard("RR", p.brakesDamage.getOrElse(RR) { 0 }, "${p.brakeTemp.getOrElse(RR) { 0 }}°", Modifier.weight(1f))
                    }

                    Box(Modifier.height(2.dp))
                    Label("TYRE BLISTERS / DAMAGE", Muted, 9.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val flPct = max(p.tyreWear[FL].toInt(), p.tyreDamage[FL])
                        val frPct = max(p.tyreWear[FR].toInt(), p.tyreDamage[FR])
                        CornerMiniCard("LF", flPct, "dmg ${p.tyreDamage[FL]}% · bl ${p.tyreBlisters.getOrElse(FL) { 0 }}%", Modifier.weight(1f))
                        CornerMiniCard("RF", frPct, "dmg ${p.tyreDamage[FR]}% · bl ${p.tyreBlisters.getOrElse(FR) { 0 }}%", Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val rlPct = max(p.tyreWear[RL].toInt(), p.tyreDamage[RL])
                        val rrPct = max(p.tyreWear[RR].toInt(), p.tyreDamage[RR])
                        CornerMiniCard("LR", rlPct, "dmg ${p.tyreDamage[RL]}% · bl ${p.tyreBlisters.getOrElse(RL) { 0 }}%", Modifier.weight(1f))
                        CornerMiniCard("RR", rrPct, "dmg ${p.tyreDamage[RR]}% · bl ${p.tyreBlisters.getOrElse(RR) { 0 }}%", Modifier.weight(1f))
                    }
                }
            }

            // Right: Engine / Power Unit & Gearbox (Regulation-Aware: 2025 vs 2026)
            Panel(
                Modifier.weight(0.32f).fillMaxHeight(),
                title = if (is2026) "Power Unit · 2026 (No MGU-H)" else "Power Unit · 2025 (V6 + MGU-H)",
            ) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    WearRow("ICE (Internal Combustion)", p.iceWear)
                    WearRow("TC (Turbocharger)", p.tcWear)
                    WearRow(if (is2026) "MGU-K (350 kW)" else "MGU-K (Kinetic)", p.mgukWear)
                    if (!is2026) {
                        WearRow("MGU-H (Heat)", p.mguhWear)
                    } else {
                        Row(
                            Modifier.fillMaxWidth()
                                .background(Color(0xFF0D1117), RoundedCornerShape(6.dp))
                                .border(1.dp, PanelEdge, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("MGU-H", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            Text("REMOVED IN 2026 REGS", color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = Mono)
                        }
                    }
                    WearRow("ES (Energy Store)", p.esWear)
                    WearRow("CE (Control Electronics)", p.ceWear)
                    WearRow("Gearbox", p.gearboxDamage)
                    WearRow("Engine Core Damage", p.engineDamage)

                    Box(Modifier.height(2.dp))
                    StatusRow(
                        label = "ERS Electronics",
                        fault = p.ersFault,
                    )
                    Row(
                        Modifier.fillMaxWidth()
                            .background(Color(0xFF0D1117), RoundedCornerShape(6.dp))
                            .border(1.dp, PanelEdge, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Engine Temp", color = Muted, fontSize = 11.sp)
                        val tCol = when {
                            p.engineTemp >= 130 -> Color(0xFFEF4444)
                            p.engineTemp >= 118 -> Orange
                            p.engineTemp >= 108 -> Yellow
                            else -> Green
                        }
                        Text("${p.engineTemp}°C", color = tCol, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun VehicleDamageHud(p: Player, is2026: Boolean, modifier: Modifier) {
    Column(
        modifier
            .background(Color(0xFF13161B), RoundedCornerShape(10.dp))
            .border(1.dp, PanelEdge, RoundedCornerShape(10.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("VEHICLE DAMAGE", color = Yellow, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 0.8.sp)
            Text(if (is2026) "2026" else "2025", color = Muted, fontSize = 10.sp, fontFamily = Mono, fontWeight = FontWeight.Bold)
        }

        // Main wireframe schematic + 5 right-side status icon tiles (matching F1 HUD)
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WireframeCarCanvas(p, is2026, Modifier.weight(1f).fillMaxHeight())
            StatusIconColumn(p, Modifier.width(34.dp).fillMaxHeight())
        }

        // Bottom 2x2 LF / RF / LR / RR tyre status blocks (matching F1 HUD)
        val lf = max(p.tyreWear[FL].toInt(), p.tyreDamage[FL])
        val rf = max(p.tyreWear[FR].toInt(), p.tyreDamage[FR])
        val lr = max(p.tyreWear[RL].toInt(), p.tyreDamage[RL])
        val rr = max(p.tyreWear[RR].toInt(), p.tyreDamage[RR])
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TyreHudBlock("LF", lf, Modifier.weight(1f))
                TyreHudBlock("RF", rf, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TyreHudBlock("LR", lr, Modifier.weight(1f))
                TyreHudBlock("RR", rr, Modifier.weight(1f))
            }
        }

        // Unified 4-stage legend
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LegendDot("<20%", Green)
            LegendDot("20-44%", Yellow)
            LegendDot("45-69%", Orange)
            LegendDot("≥70%", Color(0xFFEF4444))
        }
    }
}

@Composable
private fun TyreHudBlock(label: String, pct: Int, modifier: Modifier) {
    val c = componentWearColor(pct)
    val severe = pct >= 45
    Row(
        modifier
            .height(26.dp)
            .background(if (severe) c.copy(alpha = 0.85f) else c.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
            .border(1.dp, c.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = if (severe) Color.Black else TextHi, fontWeight = FontWeight.Black, fontSize = 11.sp, fontFamily = Mono)
        Text("$pct%", color = if (severe) Color.Black else c, fontWeight = FontWeight.Bold, fontSize = 10.sp, fontFamily = Mono)
    }
}

@Composable
private fun StatusIconColumn(p: Player, modifier: Modifier) {
    val aeroMax = maxOf(p.wingFL, p.wingFR, p.wingRear, p.floor, p.diffuser, p.sidepod)
    val oilPct = when {
        p.engineTemp >= 130 -> 80
        p.engineTemp >= 118 -> 55
        p.engineTemp >= 108 -> 30
        else -> p.engineDamage
    }
    val aeroPct = if (p.drsFault) max(aeroMax, 75) else aeroMax
    val ersPct = if (p.ersFault) max(p.esWear, 75) else max(p.esWear, p.ceWear)
    val engPct = if (p.engineBlown || p.engineSeized) 100 else max(p.engineDamage, p.iceWear)
    val gbxPct = p.gearboxDamage

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
        HudStatusIcon(0, oilPct, Modifier.size(32.dp))
        HudStatusIcon(1, aeroPct, Modifier.size(32.dp))
        HudStatusIcon(2, ersPct, Modifier.size(32.dp))
        HudStatusIcon(3, engPct, Modifier.size(32.dp))
        HudStatusIcon(4, gbxPct, Modifier.size(32.dp))
    }
}

@Composable
private fun HudStatusIcon(kind: Int, pct: Int, modifier: Modifier) {
    val c = componentWearColor(pct)
    val active = pct >= 20
    Canvas(
        modifier
            .background(if (active) c.copy(alpha = 0.16f) else Color(0xFF1A1E24), RoundedCornerShape(4.dp))
            .border(1.dp, if (active) c else Color(0xFF2B313B), RoundedCornerShape(4.dp)),
    ) {
        val w = size.width
        val h = size.height
        val col = if (active) c else Color(0xFF566070)
        val stroke = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            0 -> {
                // Oil / Temp warning can icon
                drawRect(col, Offset(w * 0.25f, h * 0.44f), Size(w * 0.38f, h * 0.26f), style = stroke)
                drawLine(col, Offset(w * 0.63f, h * 0.50f), Offset(w * 0.78f, h * 0.36f), 2.2f)
                drawCircle(col, 2.2f, Offset(w * 0.80f, h * 0.46f))
            }
            1 -> {
                // Aero / Floor fluid wave icon (highlighted in screenshot)
                drawRect(col, Offset(w * 0.22f, h * 0.24f), Size(w * 0.56f, h * 0.52f), style = stroke)
                val wave = Path().apply {
                    moveTo(w * 0.26f, h * 0.56f)
                    lineTo(w * 0.38f, h * 0.46f)
                    lineTo(w * 0.50f, h * 0.58f)
                    lineTo(w * 0.62f, h * 0.46f)
                    lineTo(w * 0.74f, h * 0.56f)
                }
                drawPath(wave, col, style = stroke)
            }
            2 -> {
                // ERS / Battery icon
                drawRect(col, Offset(w * 0.20f, h * 0.34f), Size(w * 0.54f, h * 0.32f), style = stroke)
                drawRect(col, Offset(w * 0.74f, h * 0.43f), Size(w * 0.07f, h * 0.14f))
                drawLine(col, Offset(w * 0.35f, h * 0.44f), Offset(w * 0.35f, h * 0.56f), 2f)
                drawLine(col, Offset(w * 0.55f, h * 0.44f), Offset(w * 0.55f, h * 0.56f), 2f)
            }
            3 -> {
                // Engine block icon
                drawRect(col, Offset(w * 0.28f, h * 0.36f), Size(w * 0.44f, h * 0.32f), style = stroke)
                drawLine(col, Offset(w * 0.40f, h * 0.26f), Offset(w * 0.60f, h * 0.26f), 2.2f)
                drawLine(col, Offset(w * 0.20f, h * 0.45f), Offset(w * 0.28f, h * 0.45f), 2.2f)
                drawLine(col, Offset(w * 0.72f, h * 0.45f), Offset(w * 0.80f, h * 0.45f), 2.2f)
            }
            else -> {
                // Thermometer / Gearbox temp icon
                drawLine(col, Offset(w * 0.50f, h * 0.22f), Offset(w * 0.50f, h * 0.66f), 2.5f)
                drawCircle(col, w * 0.10f, Offset(w * 0.50f, h * 0.72f))
                drawLine(col, Offset(w * 0.50f, h * 0.35f), Offset(w * 0.66f, h * 0.35f), 2f)
                drawLine(col, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.66f, h * 0.50f), 2f)
            }
        }
    }
}

/**
 * Top-down wireframe F1 car schematic matching the F1 25/26 VEHICLE DAMAGE HUD,
 * with unified 4-stage Green -> Yellow -> Orange -> Red damage colouring.
 */
@Composable
private fun WireframeCarCanvas(p: Player, is2026: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val carH = min(h * 0.94f, w * 1.95f)
        val carW = carH * (if (is2026) 0.46f else 0.50f)
        val top = (h - carH) / 2f
        fun yAt(f: Float) = top + carH * f

        // 1. Underfloor outer plank wireframe
        val floorCol = componentWearColor(p.floor)
        val floorPath = Path().apply {
            moveTo(cx - carW * 0.30f, yAt(0.36f))
            lineTo(cx + carW * 0.30f, yAt(0.36f))
            lineTo(cx + carW * 0.32f, yAt(0.82f))
            lineTo(cx - carW * 0.32f, yAt(0.82f))
            close()
        }
        drawPath(floorPath, floorCol.copy(alpha = 0.08f))
        drawPath(floorPath, floorCol, style = Stroke(2f, join = StrokeJoin.Round))

        // 2. Front Wing (Left + Right halves with endplates)
        val flCol = componentWearColor(p.wingFL)
        val frCol = componentWearColor(p.wingFR)
        val fwHalf = carW * (if (is2026) 0.44f else 0.48f)
        val fwTop = yAt(0.06f)
        val fwBot = yAt(0.16f)
        // Left front wing
        drawRect(flCol.copy(alpha = 0.14f), Offset(cx - fwHalf, fwTop), Size(fwHalf - 3f, fwBot - fwTop))
        drawRect(flCol, Offset(cx - fwHalf, fwTop), Size(fwHalf - 3f, fwBot - fwTop), style = Stroke(2f))
        drawLine(flCol, Offset(cx - fwHalf, fwTop - 4f), Offset(cx - fwHalf, fwBot + 3f), 3f)
        // Right front wing
        drawRect(frCol.copy(alpha = 0.14f), Offset(cx + 3f, fwTop), Size(fwHalf - 3f, fwBot - fwTop))
        drawRect(frCol, Offset(cx + 3f, fwTop), Size(fwHalf - 3f, fwBot - fwTop), style = Stroke(2f))
        drawLine(frCol, Offset(cx + fwHalf, fwTop - 4f), Offset(cx + fwHalf, fwBot + 3f), 3f)

        // 3. Suspension wishbones & 4 Wheels (LF, RF, LR, RR)
        val wheelW = carW * 0.16f
        val wheelH = carH * 0.13f
        fun drawCorner(wx: Float, wy: Float, idx: Int, isFront: Boolean) {
            val tyrePct = max(p.tyreWear[idx].toInt(), p.tyreDamage[idx])
            val brkPct = p.brakesDamage.getOrElse(idx) { 0 }
            val tCol = componentWearColor(tyrePct)
            val bCol = componentWearColor(brkPct)
            val isLeft = wx < cx
            val innerEdgeX = if (isLeft) wx + wheelW else wx
            val chassisX = if (isLeft) cx - carW * 0.08f else cx + carW * 0.08f
            val suspY = wy + wheelH * 0.5f
            // Wishbone triangle wireframe
            drawLine(tCol, Offset(innerEdgeX, wy + wheelH * 0.22f), Offset(chassisX, suspY - carH * (if (isFront) 0.02f else 0.01f)), 2f)
            drawLine(tCol, Offset(innerEdgeX, wy + wheelH * 0.78f), Offset(chassisX, suspY + carH * (if (isFront) 0.03f else 0.02f)), 2f)
            drawLine(bCol, Offset(innerEdgeX, suspY), Offset(chassisX, suspY), 2.5f)
            // Tyre wireframe
            drawRoundRect(tCol.copy(alpha = 0.14f), Offset(wx, wy), Size(wheelW, wheelH), CornerRadius(6f))
            drawRoundRect(tCol, Offset(wx, wy), Size(wheelW, wheelH), CornerRadius(6f), style = Stroke(2.4f))
        }
        drawCorner(cx - carW * 0.48f, yAt(0.20f), FL, isFront = true)
        drawCorner(cx + carW * 0.48f - wheelW, yAt(0.20f), FR, isFront = true)
        drawCorner(cx - carW * 0.48f, yAt(0.71f), RL, isFront = false)
        drawCorner(cx + carW * 0.48f - wheelW, yAt(0.71f), RR, isFront = false)

        // 4. Sidepods (Left & Right curved wireframe)
        val spCol = componentWearColor(p.sidepod)
        val leftPod = Path().apply {
            moveTo(cx - carW * 0.11f, yAt(0.36f))
            cubicTo(cx - carW * 0.30f, yAt(0.38f), cx - carW * 0.30f, yAt(0.55f), cx - carW * 0.18f, yAt(0.72f))
            lineTo(cx - carW * 0.10f, yAt(0.74f))
            close()
        }
        val rightPod = Path().apply {
            moveTo(cx + carW * 0.11f, yAt(0.36f))
            cubicTo(cx + carW * 0.30f, yAt(0.38f), cx + carW * 0.30f, yAt(0.55f), cx + carW * 0.18f, yAt(0.72f))
            lineTo(cx + carW * 0.10f, yAt(0.74f))
            close()
        }
        drawPath(leftPod, spCol.copy(alpha = 0.16f))
        drawPath(leftPod, spCol, style = Stroke(2f, join = StrokeJoin.Round))
        drawPath(rightPod, spCol.copy(alpha = 0.16f))
        drawPath(rightPod, spCol, style = Stroke(2f, join = StrokeJoin.Round))

        // 5. Nosecone, Halo & Central Monocoque + Engine Cover
        val noseCol = componentWearColor(max(p.wingFL, p.wingFR))
        val engCol = componentWearColor(max(p.engineDamage, p.engineWear))
        val nose = Path().apply {
            moveTo(cx - carW * 0.05f, yAt(0.02f))
            lineTo(cx + carW * 0.05f, yAt(0.02f))
            lineTo(cx + carW * 0.11f, yAt(0.34f))
            lineTo(cx - carW * 0.11f, yAt(0.34f))
            close()
        }
        drawPath(nose, Color(0xFF14181F))
        drawPath(nose, noseCol, style = Stroke(2f, join = StrokeJoin.Round))

        // Cockpit + Engine spine wireframe
        val body = Path().apply {
            moveTo(cx - carW * 0.11f, yAt(0.34f))
            lineTo(cx + carW * 0.11f, yAt(0.34f))
            lineTo(cx + carW * 0.12f, yAt(0.62f))
            lineTo(cx + carW * 0.07f, yAt(0.84f))
            lineTo(cx - carW * 0.07f, yAt(0.84f))
            lineTo(cx - carW * 0.12f, yAt(0.62f))
            close()
        }
        drawPath(body, engCol.copy(alpha = 0.12f))
        drawPath(body, engCol, style = Stroke(2f, join = StrokeJoin.Round))
        // Halo arch
        drawOval(Color(0xFF10141A), Offset(cx - carW * 0.07f, yAt(0.35f)), Size(carW * 0.14f, carH * 0.11f))
        drawOval(Color(0xFFCBD5E1), Offset(cx - carW * 0.07f, yAt(0.35f)), Size(carW * 0.14f, carH * 0.11f), style = Stroke(2.4f))
        drawLine(Color(0xFFCBD5E1), Offset(cx, yAt(0.34f)), Offset(cx, yAt(0.41f)), 2.2f)

        // 6. Diffuser & Rear Wing
        val diffCol = componentWearColor(p.diffuser)
        drawRect(diffCol.copy(alpha = 0.16f), Offset(cx - carW * 0.19f, yAt(0.84f)), Size(carW * 0.38f, carH * 0.045f))
        drawRect(diffCol, Offset(cx - carW * 0.19f, yAt(0.84f)), Size(carW * 0.38f, carH * 0.045f), style = Stroke(2f))

        val rwCol = componentWearColor(p.wingRear)
        val rwW = carW * (if (is2026) 0.54f else 0.60f)
        val rwTop = yAt(0.89f)
        val rwH = carH * 0.07f
        drawRect(rwCol.copy(alpha = 0.18f), Offset(cx - rwW / 2f, rwTop), Size(rwW, rwH))
        drawRect(rwCol, Offset(cx - rwW / 2f, rwTop), Size(rwW, rwH), style = Stroke(2.2f))
        drawLine(rwCol, Offset(cx - rwW / 2f, rwTop + rwH * 0.5f), Offset(cx + rwW / 2f, rwTop + rwH * 0.5f), 1.6f)
    }
}

@Composable
private fun DamageHeader(f: Frame, is2026: Boolean) {
    val p = f.p
    Row(
        Modifier.fillMaxWidth().background(PanelBg, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Pill(
            text = if (is2026) "2026 REGS CAR" else "2025 REGS CAR",
            color = if (is2026) Cyan else Orange,
        )
        Text(
            text = if (is2026) "50/50 Hybrid · No MGU-H · Active Aero" else "V6 Hybrid · MGU-H + MGU-K · DRS",
            color = TextHi,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Label("·  ${f.sessionLabel}", Muted, 11.sp)
        Box(Modifier.weight(1f))
        if (p.engineBlown) Pill("ENGINE BLOWN", Color(0xFFEF4444))
        if (p.engineSeized) Pill("ENGINE SEIZED", Color(0xFFEF4444))
        if (p.drsFault) Pill(if (is2026) "ACTIVE AERO FAULT" else "DRS FAULT", Color(0xFFEF4444))
        if (p.ersFault) Pill("ERS FAULT", Color(0xFFEF4444))
        val bodyMax = maxOf(p.wingFL, p.wingFR, p.wingRear, p.floor, p.diffuser, p.sidepod)
        val puMax = maxOf(p.engineWear, p.engineDamage, p.gearboxDamage)
        Chip("BODY MAX", "$bodyMax%", componentWearColor(bodyMax))
        Chip("PU / GBX MAX", "$puMax%", componentWearColor(puMax))
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.width(7.dp).height(7.dp).background(color, RoundedCornerShape(4.dp)))
        Text(label, color = Muted, fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun WearRow(name: String, pct: Int) {
    val c = componentWearColor(pct)
    Column(
        Modifier.fillMaxWidth()
            .background(Color(0xFF0D1117), RoundedCornerShape(6.dp))
            .border(1.dp, if (pct >= 45) c.copy(alpha = 0.55f) else PanelEdge, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(name, color = TextHi, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            Text("$pct%", color = c, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        Box(Modifier.height(3.dp))
        HBar(pct / 100f, c, Modifier.fillMaxWidth(), height = 5.dp)
    }
}

@Composable
private fun StatusRow(label: String, fault: Boolean) {
    val c = if (fault) Color(0xFFEF4444) else Green
    Row(
        Modifier.fillMaxWidth()
            .background(Color(0xFF0D1117), RoundedCornerShape(6.dp))
            .border(1.dp, if (fault) c.copy(alpha = 0.6f) else PanelEdge, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = TextHi, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Pill(if (fault) "FAULT" else "NOMINAL", c, filled = fault)
    }
}

@Composable
private fun CornerMiniCard(corner: String, pct: Int, sub: String, modifier: Modifier) {
    val c = componentWearColor(pct)
    Column(
        modifier
            .background(Color(0xFF0D1117), RoundedCornerShape(6.dp))
            .border(1.dp, if (pct >= 45) c.copy(alpha = 0.5f) else PanelEdge, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(corner, color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text("$pct%", color = c, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        }
        Text(sub, color = Muted, fontSize = 8.sp, fontFamily = Mono, maxLines = 1)
    }
}
