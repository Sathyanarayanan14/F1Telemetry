package com.f1pit.core

import kotlin.math.ceil
import kotlin.math.sqrt

/** Numbers behind every strategy answer. They are also printed into the language model's fact sheet. */
data class Analysis(
    val gapAheadS: Float = 0f, val gapBehindS: Float = 0f,
    val closeRateS: Float = 0f,            // seconds per lap gained on the car ahead (+ = closing)
    val catchLaps: Int = -1,               // laps until inside one second of the car ahead, -1 = never at this rate
    val tyreLifeLaps: Int = -1,            // laps until 70 percent wear
    val lapsLeft: Int = 0,
    val needsStop: Boolean = false,        // tyres will not last to the flag
    val undercutNeedS: Float? = null,      // seconds still missing for an undercut (<= 0 means it works)
    val freshGainPerLapS: Float = 0f,
    val aheadTyreAge: Int = -1, val aheadCompound: Int = 0,
    val behindTyreAge: Int = -1, val behindCompound: Int = 0,
    val paceDeltaAheadS: Float = 0f,       // my last lap minus the car ahead's last lap (+ = he is faster)
    val paceDeltaBehindS: Float = 0f,
    val weakSector: Int = 0,               // 1..3, the sector where the last lap lost most time (0 = unknown)
    val weakSectorLossS: Float = 0f,
    val stopsNeeded: Int = 0,
    val setLifeLaps: Int = 0,
    val consistencyS: Float = -1f,
)

/** Turns the live numbers into recommendations. Pure logic, no wording beyond the answer sentences. */
class Strategist(private val pb: Phrasebook) {

    private fun s1(x: Float) = "%.1f".format(x)
    private fun s2(x: Float) = "%.2f".format(x)

    fun carAhead(f: Frame): Row? = f.rows.firstOrNull { it.position == f.p.position - 1 && !it.isPlayer }
    fun carBehind(f: Frame): Row? = f.rows.firstOrNull { it.position == f.p.position + 1 && !it.isPlayer }

    fun analyse(f: Frame, ins: Insights): Analysis {
        val p = f.p
        val a = carAhead(f); val b = carBehind(f)
        val gapA = if (a != null && p.gapAheadMs > 0) p.gapAheadMs / 1000f else 0f
        val gapB = if (b != null && p.gapBehindMs > 0) p.gapBehindMs / 1000f else 0f
        val rate = -ins.aheadTrendS
        val catchLaps = when {
            gapA <= 1f -> 0
            rate > 0.1f -> ceil((gapA - 1f) / rate).toInt()
            else -> -1
        }
        val life = ins.lapsToWear70
        val left = if (f.isRace) f.lapsLeft else 0
        val needs = f.isRace && left > 0 && life >= 0 && left > life + 1
        val fresh = if (ins.degConfidence > 0.3f) ins.degSPerLap * (p.tyreAgeLaps - 1).coerceAtLeast(0) else 0f
        var uc: Float? = null
        if (f.isRace && a != null && gapA > 0f) uc = ins.pitLossS - gapA - 3f * fresh
        val myLast = p.lastLapMs
        val da = if (a != null && a.lastLapMs > 0 && myLast > 0) (myLast - a.lastLapMs) / 1000f else 0f
        val db = if (b != null && b.lastLapMs > 0 && myLast > 0) (myLast - b.lastLapMs) / 1000f else 0f
        var ws = 0; var wl = 0f
        ins.lastReport?.sectorDelta?.forEachIndexed { i, ms -> if (ms / 1000f > wl + 0.05f) { ws = i + 1; wl = ms / 1000f } }
        val setLife = if (ins.wearPerLap > 0.2f) (70f / ins.wearPerLap).toInt() else 0
        val stops = if (f.isRace && setLife > 0 && left > 0) maxOf(0, ceil((left - (setLife - p.tyreAgeLaps).coerceAtLeast(0)).toDouble() / setLife).toInt()) else 0
        val laps = f.laps.filter { it.valid }.takeLast(6).map { it.ms / 1000f }
        val cons = if (laps.size >= 4) { val m = laps.average().toFloat(); sqrt(laps.map { (it - m) * (it - m) }.average().toFloat()) } else -1f
        return Analysis(gapA, gapB, rate, catchLaps, life, left, needs, uc, fresh, a?.tyreAge ?: -1, a?.compound ?: 0, b?.tyreAge ?: -1, b?.compound ?: 0,
            da, db, ws, wl, stops, setLife, cons)
    }

    /** Printed into the language model's prompt so every number it may quote is on the page. */
    fun facts(f: Frame, ins: Insights): String {
        val a = analyse(f, ins); val sb = StringBuilder()
        if (a.gapAheadS > 0) sb.append("Gap ahead ${s1(a.gapAheadS)} s, closing rate ${s2(a.closeRateS)} s per lap, catch in ${a.catchLaps} laps. Ahead tyre age ${a.aheadTyreAge} laps, pace difference ${s2(a.paceDeltaAheadS)} s.\n")
        if (a.gapBehindS > 0) sb.append("Gap behind ${s1(a.gapBehindS)} s. Behind tyre age ${a.behindTyreAge} laps, pace difference ${s2(a.paceDeltaBehindS)} s.\n")
        if (a.tyreLifeLaps >= 0) sb.append("Tyre life ${a.tyreLifeLaps} laps to 70 percent, laps left ${a.lapsLeft}, set life ${a.setLifeLaps} laps, stops needed ${a.stopsNeeded}.\n")
        a.undercutNeedS?.let { sb.append("Undercut check: pit loss ${s1(ins.pitLossS)} s, fresh tyres gain about ${s2(a.freshGainPerLapS)} s per lap, still missing ${s1(it)} s.\n") }
        if (a.weakSector > 0) sb.append("Weakest sector last lap: sector ${a.weakSector}, lost ${s2(a.weakSectorLossS)} s.\n")
        if (a.consistencyS >= 0) sb.append("Lap-time spread ${s2(a.consistencyS)} s over the last laps.\n")
        return sb.toString()
    }

    // ---------------- answers ----------------

    fun pushOrSave(f: Frame, ins: Insights): String {
        val p = f.p; val a = analyse(f, ins); val ahead = carAhead(f)
        if (ahead == null || a.gapAheadS <= 0f) return pb.pick("Nobody in reach ahead. Run your own race and look after the tyres.", "Clear road in front. No need to push, keep the lap times steady.")
        val aheadName = Names.fullDriverName(ahead.fullName.ifBlank { ahead.name })
        val sec = if (a.weakSector > 0) " Your lap is leaking time in sector ${a.weakSector}, ${s2(a.weakSectorLossS)} there." else ""
        val g = s1(a.gapAheadS)
        return when {
            a.gapAheadS < 1f && p.maxWear < 65f -> "$aheadName is $g ahead, inside range. Attack now, and use your energy on the next straight."
            a.gapAheadS < 1f -> "You're inside range of $aheadName but the tyres are at ${p.maxWear.toInt()} percent. One clean attempt, then think about the stop."
            a.catchLaps in 1..8 && !(a.needsStop && a.catchLaps > a.tyreLifeLaps) ->
                "Gap to $aheadName is $g and you're taking ${s2(a.closeRateS)} a lap. You catch him in about ${a.catchLaps} laps. Keep pushing, the tyres can take it.$sec"
            a.catchLaps > 0 && a.needsStop ->
                "You'd need ${a.catchLaps} laps to catch $aheadName but the tyres only have ${a.tyreLifeLaps} to seventy percent. Don't burn them, save them for after the stop.$sec"
            a.closeRateS <= 0.1f && p.maxWear >= 50f -> "Gap to $aheadName is $g and not closing. The tyres are at ${p.maxWear.toInt()} percent, so save them and wait for the stop."
            a.closeRateS <= 0.1f -> "Gap to $aheadName is $g and static. You can lift the pace a little for the tyres, or find the time.$sec"
            else -> "Gap to $aheadName is $g, closing slowly at ${s2(a.closeRateS)} a lap. Not worth burning the tyres for yet.$sec"
        }
    }

    fun undercut(f: Frame, ins: Insights): String {
        val p = f.p; val a = analyse(f, ins); val ahead = carAhead(f)
        if (!f.isRace) return "The undercut only matters in a race, not in ${f.sessionLabel}."
        if (f.isSprint) return "It's a Sprint race — no mandatory pit stops, so don't box unless the tyres fall off a cliff or it rains!"
        if (ahead == null || a.gapAheadS <= 0f) return "Nobody ahead to undercut — clean air is yours!"
        val aheadName = Names.fullDriverName(ahead.fullName.ifBlank { ahead.name })
        val need = a.undercutNeedS ?: return "I don't have the numbers for an undercut yet."
        val rj = ins.rejoin
        val base = "Pit loss is ${s1(ins.pitLossS)}, $aheadName is ${s1(a.gapAheadS)} ahead"
        val tyres = if (a.aheadTyreAge >= 0) ", his tyres are ${a.aheadTyreAge} laps old against your ${p.tyreAgeLaps}" else ""
        return when {
            ins.degConfidence <= 0.3f -> "$base$tyres. I haven't learned your tyre drop-off yet, so I can't price the undercut. As a rule, it works when your tyres are older and he's inside ten seconds."
            need <= 0f -> "$base$tyres. Fresh tyres are worth about ${s2(a.freshGainPerLapS)} a lap, so the undercut is on. Box this lap${rj?.let { " and you come out P${it.position}" } ?: ""}."
            need < 3f -> "$base$tyres. Fresh tyres give about ${s2(a.freshGainPerLapS)} a lap, you're still ${s1(need)} short. Close the gap a bit more and it comes on."
            else -> "$base$tyres. You're ${s1(need)} short even with fresh tyres. Not yet, stay out and watch his pace."
        }
    }

    fun stayOut(f: Frame, ins: Insights): String {
        val p = f.p; val a = analyse(f, ins)
        val rain = f.forecast.firstOrNull { it.rainPct >= 50 && it.offsetMin > 0 }
        return when {
            p.maxWear >= 70f -> "Worst tyre is ${p.maxWear.toInt()} percent. No, they're done. Box."
            rain != null && f.weather < 3 -> "Rain ${rain.rainPct} percent in ${rain.offsetMin} minutes. Stay out if the stop can wait for the rain, it would save a stop."
            a.tyreLifeLaps >= 0 && f.isRace && a.lapsLeft > 0 && !a.needsStop -> "Yes. The tyres have ${a.tyreLifeLaps} laps to seventy percent and there are ${a.lapsLeft} to go. You can make it to the flag."
            a.tyreLifeLaps >= 0 && f.isRace -> "You can stay out another ${a.tyreLifeLaps} laps, but there are ${a.lapsLeft} to go. Plan the stop in that window." + (ins.pitGainS?.let { if (it > 2f) " Stopping now gains about ${s1(it)}." else "" } ?: "")
            p.maxWear < 40f -> "Yes, tyres are only at ${p.maxWear.toInt()} percent. No reason to stop."
            else -> "Tyres are at ${p.maxWear.toInt()} percent. You can stay out a few more laps but I'd plan the stop."
        }
    }

    fun defend(f: Frame, ins: Insights): String {
        val p = f.p; val a = analyse(f, ins); val behind = carBehind(f)
        if (p.fiaFlag == 2) return "Blue flag. Let him through at the next safe place, don't fight it."
        if (behind == null || a.gapBehindS <= 0f) return "Nobody close behind you."
        val behindName = Names.fullDriverName(behind.fullName.ifBlank { behind.name })
        val ers = (p.ersStoreJ / 40000f).toInt()
        val tyre = if (a.behindTyreAge >= 0) " His tyres are ${a.behindTyreAge} laps old against your ${p.tyreAgeLaps}." else ""
        return when {
            a.gapBehindS < 1f -> "$behindName is ${s1(a.gapBehindS)} behind, in range.$tyre Cover the inside into the braking zone and keep your energy for the exit, you have $ers percent."
            ins.behindTrendS < -0.2f -> "$behindName is ${s1(a.gapBehindS)} back and taking ${s2(-ins.behindTrendS)} a lap off you.$tyre Don't fight it yet, keep your tyres and be ready to defend when he arrives."
            else -> "$behindName is ${s1(a.gapBehindS)} behind and not closing.$tyre Stay on the racing line and keep the pace."
        }
    }

    fun attack(f: Frame, ins: Insights): String {
        val p = f.p; val a = analyse(f, ins); val ahead = carAhead(f)
        if (ahead == null || a.gapAheadS <= 0f) return "Nobody in front of you."
        val aheadName = Names.fullDriverName(ahead.fullName.ifBlank { ahead.name })
        val ers = (p.ersStoreJ / 40000f).toInt()
        val avail = if (f.format == 2026) (if (p.overtakeAvailable) "Overtake mode is ready." else "Overtake mode is not available yet.") else (if (p.drsAllowed) "DRS is available." else "DRS is not available yet.")
        val pace = when {
            a.paceDeltaAheadS > 0.2f -> " He's ${s2(a.paceDeltaAheadS)} quicker per lap than you, so you won't pass on pace alone."
            a.paceDeltaAheadS < -0.2f -> " You're ${s2(-a.paceDeltaAheadS)} a lap faster than him."
            else -> ""
        }
        val tyre = if (a.aheadTyreAge >= 0) " His tyres are ${a.aheadTyreAge} laps old." else ""
        return "$aheadName is ${s1(a.gapAheadS)} ahead.$pace$tyre $avail You have $ers percent energy. Get a good exit onto the straight and go for it at the end."
    }

    fun tyreManage(f: Frame, ins: Insights): String {
        val p = f.p
        val parts = ArrayList<String>()
        val fronts = p.frontWear; val rears = p.rearWear
        if (fronts - rears > 6f) parts += "The fronts are working harder, ${fronts.toInt()} against ${rears.toInt()}. Brake a touch earlier and ease the steering in."
        else if (rears - fronts > 6f) parts += "The rears are working harder, ${rears.toInt()} against ${fronts.toInt()}. Be gentler on the throttle on exit."
        if (p.leftWear - p.rightWear > 6f) parts += "The left side is taking more, so be smoother in the right-handers' exits and lower the kerb use."
        else if (p.rightWear - p.leftWear > 6f) parts += "The right side is taking more, so be smoother through the lefts."
        val hot = p.tyreSurface.maxOrNull() ?: 0
        if (hot > 108) parts += "Surface is ${hot}, too hot. Lift and coast a little and take less steering."
        else if (hot in 1..75) parts += "Surface is only ${hot}. They need heat, so push the out lap harder."
        if (ins.degConfidence > 0.35f && ins.degSPerLap > 0.15f) parts += "You're losing ${s2(ins.degSPerLap)} a lap to wear, so a longer stint isn't going to work."
        if (parts.isEmpty()) parts += pb.pick("Tyres are healthy at ${p.maxWear.toInt()} percent. Keep your inputs smooth and they'll go the distance.", "Nothing to fix. Worst tyre is ${p.maxWear.toInt()} percent, just keep it tidy.")
        return parts.joinToString(" ")
    }

    fun fuelSave(f: Frame, ins: Insights): String {
        val p = f.p
        val margin = if (f.isRace && f.totalLaps > 0) p.fuelRemainingLaps - f.lapsLeft else null
        return when {
            margin == null -> "No fuel target in this session. Use the standard mix."
            margin < -0.5f -> "You're ${s1(-margin)} laps short. Lean the mix and lift and coast into the heavy braking zones."
            margin > 2.5f -> "You're ${s1(margin)} laps up, so you can run the rich mix and push."
            else -> "Fuel is on target, ${s1(margin)} laps in hand. Stay on standard."
        }
    }

    fun ersPlan(f: Frame, ins: Insights): String {
        val p = f.p; val a = analyse(f, ins)
        val pctE = (p.ersStoreJ / 40000f).toInt()
        val mode = Names.ersMode(p.ersDeployMode).lowercase()
        val situation = when {
            a.gapAheadS in 0.01f..1.2f -> "You're close behind the car ahead, so save the battery for the main straight and attack there."
            a.gapBehindS in 0.01f..1.2f -> "He's right behind you, so keep about a third in the battery for the exit of the last corner."
            else -> "No one in range. Harvest hard under braking and use the standard mode."
        }
        return "Battery is $pctE percent, mode $mode. $situation"
    }

    fun compound(f: Frame, ins: Insights): String {
        val p = f.p; val a = analyse(f, ins)
        if (!f.isRace) return "In ${f.sessionLabel}, pick the compound that fits your run plan — Softs for a hot lap, Mediums for race sims."
        if (f.isSprint) return "No mandatory compound rule in a Sprint! Only box if wear is critical or weather forces inters."
        val used = f.stints.map { it.visual }.toSet() + p.tyreCompound
        val dry = used.filter { it in 16..18 }.toSet()
        val must = if (dry.size < 2) " You still need a second dry compound, so skip the ${Names.compoundName(p.tyreCompound).lowercase()}s." else ""
        val left = a.lapsLeft
        val pick = when {
            left <= 0 -> return "I don't have a race distance to work from."
            left <= 15 -> "softs"
            left <= 28 -> "mediums"
            else -> "hards"
        }
        return "There are $left laps to go, so go for the $pick.$must"
    }

    fun racePace(f: Frame, ins: Insights): String {
        val p = f.p; val a = analyse(f, ins)
        val sb = ArrayList<String>()
        if (carAhead(f) != null && a.paceDeltaAheadS != 0f) sb += if (a.paceDeltaAheadS > 0) "The car ahead is ${s2(a.paceDeltaAheadS)} a lap quicker" else "You're ${s2(-a.paceDeltaAheadS)} a lap quicker than the car ahead"
        if (carBehind(f) != null && a.paceDeltaBehindS != 0f) sb += if (a.paceDeltaBehindS > 0) "the car behind is ${s2(a.paceDeltaBehindS)} quicker than you" else "you're ${s2(-a.paceDeltaBehindS)} a lap quicker than the car behind"
        if (sb.isEmpty()) return "I don't have enough laps from the cars around you yet. Your last lap was ${Fmt.lap(p.lastLapMs)}."
        return sb.joinToString(", ").replaceFirstChar { it.uppercase() } + "."
    }

    fun stintPlan(f: Frame, ins: Insights): String {
        val p = f.p; val a = analyse(f, ins)
        if (!f.isRace) return "No stint plan needed in ${f.sessionLabel} — focus on car balance and sectors."
        if (f.isSprint) return "Sprint race: ${a.lapsLeft} laps left, zero mandatory pit stops! Push to the flag!"
        if (a.setLifeLaps == 0) return "I need a few more laps to learn your wear rate before I can plan the stints. You've done ${p.numPitStops} stop${if (p.numPitStops == 1) "" else "s"} so far."
        val tail = when (a.stopsNeeded) { 0 -> "You can go to the end on these." ; 1 -> "That is one more stop."; else -> "That is ${a.stopsNeeded} more stops." }
        return "At ${s1(ins.wearPerLap)} percent a lap a set lasts about ${a.setLifeLaps} laps. With ${a.lapsLeft} to go: $tail"
    }

    fun fastestLap(f: Frame): String {
        val best = f.rows.filter { it.bestLapMs > 0 }.minByOrNull { it.bestLapMs } ?: return "Nobody has set a lap yet."
        val me = f.p.bestLapMs
        val bestName = Names.fullDriverName(best.fullName.ifBlank { best.name })
        return if (best.isPlayer) "You hold the fastest lap, ${Fmt.lap(best.bestLapMs)}."
        else "$bestName has the fastest lap, ${Fmt.lap(best.bestLapMs)}." + if (me > 0) " You're ${s2((me - best.bestLapMs) / 1000f)} off it." else ""
    }

    fun consistency(f: Frame, ins: Insights): String {
        val a = analyse(f, ins)
        if (a.consistencyS < 0) return "I need four clean laps to judge your consistency."
        val verdict = when { a.consistencyS < 0.3f -> "Very consistent."; a.consistencyS < 0.7f -> "Decent, there's room to tighten up."; else -> "That's scattered, work on repeating the same lap." }
        return "Your last laps vary by ${s2(a.consistencyS)} seconds. $verdict"
    }

    fun rainDecision(f: Frame): String {
        val rain = f.forecast.firstOrNull { it.rainPct >= 50 && it.offsetMin > 0 }
        val now = f.weather
        return when {
            now >= 5 -> "It's a storm out there. Full wets, and be careful."
            now == 4 -> "Heavy rain. You need the wets."
            now == 3 -> "Light rain on the track. Intermediates are right if the track is properly wet, slicks only if it's drying."
            rain != null -> "Rain ${rain.rainPct} percent in ${rain.offsetMin} minutes. Stay on slicks until it arrives, then box for inters on the first full lap of rain. Sliding at the end of a straight is your sign."
            else -> "The forecast is dry. Stay on slicks."
        }
    }
}
