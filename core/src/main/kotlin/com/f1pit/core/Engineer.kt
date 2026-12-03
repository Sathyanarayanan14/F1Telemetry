package com.f1pit.core

import kotlin.math.abs
import kotlin.math.max

/** One radio call. [cat]: info, coach, warn, praise, strategy, reply. */
data class Radio(val text: String, val priority: Int, val topic: String, val timeMs: Long, val cat: String = "info")

/**
 * Rule-based race engineer, fully offline. It reads each [Frame] together with the [Insights] from
 * the analyst and decides what is worth saying. Three things keep it from sounding like a script:
 *  - every situation has several wordings (see [Phrasebook]),
 *  - things are said again only when they have got meaningfully worse (escalation levels), not on a timer,
 *  - non-urgent calls wait for a straight, like a real engineer who does not talk mid-corner.
 */
class RaceEngineer(
    private val clock: () -> Long = System::currentTimeMillis,
    val pb: Phrasebook = Phrasebook(),
) {
    var cuesEnabled = true

    private class Pending(val radio: Radio, val window: Boolean, val expires: Long, val cue: Boolean)

    private val pending = ArrayList<Pending>()
    private val level = HashMap<String, Int>()
    private val stamp = HashMap<String, Long>()
    private var lastSpoken = -MIN_GAP_MS
    private var lastEventSeq = 0L

    // remembered state
    private var sessionKey = ""
    private var lastLap = 0
    private var lastPos = 0
    private var lastSc = 0
    private var lastPen = 0
    private var lastWarn = 0
    private var lastAge = 0
    private var lastPit = 0
    private var lastPitLimiter = false
    private var lastSector = 0
    private var lastWeather = -1
    private var baseTrackTemp = Int.MIN_VALUE
    private var otAvail = false
    private var ovtkAt = 0L
    private var hot = false
    private var cold = false
    private var lastDamage = IntArray(4)
    private val rivalPit = HashMap<Int, Int>()
    private var gridAtStart = 0
    private var startChecked = false
    private val recentLaps = ArrayList<Long>()
    private var cue: CornerStat? = null
    private var cueLap = -1
    private var focusLapCount = 0
    private var skillMemory = HashMap<String, Int>()
    private var lastFocusKey = ""
    private var lastReport: LapReport? = null

    val lastLapReport get() = lastReport

    // ---------- helpers ----------

    private fun queue(
        topic: String, cat: String, prio: Int, text: String,
        ttlS: Int = 40, window: Boolean = true, cooldownS: Int = 0, cue: Boolean = false,
    ) {
        val now = clock()
        if (cooldownS > 0) {
            val last = stamp[topic] ?: 0L
            if (now - last < cooldownS * 1000L) return
            stamp[topic] = now
        }
        pending.removeAll { it.radio.topic == topic }
        val styled = pb.style(text, prio >= 3, cat == "praise")
        pending += Pending(Radio(styled, prio, topic, now, cat), window, now + ttlS * 1000L, cue)
    }

    /** True the first time [key] reaches [lvl], and again only if it climbs higher. */
    private fun rises(key: String, lvl: Int): Boolean {
        val old = level[key] ?: Int.MIN_VALUE
        if (lvl > old) { level[key] = lvl; return true }
        return false
    }

    private fun resetPrefix(prefix: String) { level.keys.filter { it.startsWith(prefix) }.forEach { level.remove(it) } }

    private fun onStraight(f: Frame): Boolean {
        val p = f.p
        return p.speedKph < 8 || p.inPit || (p.speedKph > 40 && abs(p.steer) < 0.15f && p.brake < 0.05f && abs(p.gLat) < 1.2f)
    }

    // ---------- main entry ----------

    fun update(f: Frame, ins: Insights): List<Radio> {
        if (!f.connected || f.p.lapNum == 0) return emptyList()
        val now = clock()
        val p = f.p
        val key = "${f.trackId}/${f.sessionType}/${f.totalLaps}"
        if (key != sessionKey) { newSession(f, key) }

        events(f)
        lapLogic(f, ins)
        sectors(f, ins)
        tyres(f, ins)
        brakesAndEnergy(f, ins)
        fuel(f)
        racing(f, ins)
        strategy(f, ins)
        weather(f)
        flagsAndDamage(f)
        corners(f)
        endgame(f)
        extras(f, ins, now)

        lastPos = p.position
        lastPit = p.pitStatus
        lastPitLimiter = p.pitLimiter
        lastSc = f.safetyCar
        lastAge = p.tyreAgeLaps
        lastSector = p.sector
        return release(f, now)
    }

    /** Forget the current session so the next frame is treated as a fresh start (greeting included). */
    fun reset() { sessionKey = ""; pending.clear() }

    private fun newSession(f: Frame, key: String) {
        sessionKey = key
        level.clear(); stamp.clear(); pending.clear(); rivalPit.clear(); recentLaps.clear()
        lastLap = f.p.lapNum; lastPos = f.p.position; lastSc = f.safetyCar; lastAge = f.p.tyreAgeLaps
        lastPen = f.p.penaltiesSec; lastWarn = f.p.warnings; lastWeather = f.weather; baseTrackTemp = f.trackTemp
        lastEventSeq = f.events.lastOrNull()?.seq ?: 0L
        gridAtStart = f.p.gridPosition; startChecked = false; cue = null
        tipAt = 0L; lastUcLap = -10; planLapDone = -1; lastConsLap = 0
        val comp = Names.compoundName(f.p.tyreCompound).lowercase().let { if (it.startsWith("unknown")) "fresh" else it }
        val track = Names.track(f.trackId)
        val sess = f.sessionLabel
        when {
            f.isSprint -> queue("greet", "info", 2, pb.say("greet.sprint", "track" to track, "laps" to f.totalLaps, "compound" to comp, "temp" to f.trackTemp), window = false)
            f.isRace -> queue("greet", "info", 2, pb.say("greet.race", "track" to track, "laps" to f.totalLaps, "compound" to comp, "temp" to f.trackTemp), window = false)
            f.isSprintQuali -> queue("greet", "info", 2, pb.say("greet.sprint_quali", "session" to sess, "track" to track, "temp" to f.trackTemp), window = false)
            f.isQuali -> queue("greet", "info", 2, pb.say("greet.quali_seg", "session" to sess, "track" to track, "temp" to f.trackTemp), window = false)
            f.isTimeTrial -> queue("greet", "info", 2, pb.say("greet.tt", "track" to track), window = false)
            f.sessionType == 1 -> queue("greet", "info", 2, pb.say("greet.fp1", "track" to track, "temp" to f.trackTemp), window = false)
            f.sessionType == 2 -> queue("greet", "info", 2, pb.say("greet.fp2", "track" to track, "temp" to f.trackTemp), window = false)
            f.sessionType == 3 -> queue("greet", "info", 2, pb.say("greet.fp3", "track" to track, "temp" to f.trackTemp), window = false)
            else -> queue("greet", "info", 2, pb.say("greet.practice", "session" to sess, "track" to track), window = false)
        }
    }

    // ---------- game events ----------

    private fun events(f: Frame) {
        val p = f.p
        for (e in f.events) {
            if (e.seq <= lastEventSeq) continue
            lastEventSeq = e.seq
            val mine = e.vehicleIdx == f.playerIdx
            val involved = mine || e.other == f.playerIdx
            val nameVeh = Names.fullDriverName(f.rows.firstOrNull { it.idx == e.vehicleIdx }?.let { it.fullName.ifBlank { it.name } }.orEmpty()).ifBlank { "the car" }
            val nameOther = Names.fullDriverName(f.rows.firstOrNull { it.idx == e.other }?.let { it.fullName.ifBlank { it.name } }.orEmpty()).ifBlank { "the car" }
            when (e.code) {
                "LGOT" -> queue("lights", "info", 2, pb.say("lights"), window = false, ttlS = 8)
                "COLL" -> if (involved) queue("coll", "warn", 3, pb.say("coll"), cooldownS = 8)
                "PENA" -> if (mine) handlePenaltyEvent(e, p)
                "RTMT" -> if (!mine && e.vehicleIdx >= 0) queue("rtmt${e.vehicleIdx}", "info", 1, pb.say("rtmt", "name" to nameVeh), cooldownS = 20)
                "FTLP" -> if (mine) queue("ftlp", "praise", 2, pb.say("ftlp.me"), cooldownS = 20)
                "OVEN" -> queue("oven", "info", 2, pb.say("oven"), cooldownS = 45)
                "DRSE" -> if (f.format == 2025) queue("drse", "info", 1, pb.say("drse"), cooldownS = 45)
                "CHQF" -> queue("chqf", "info", 2, pb.say("chequered"), window = false)
                "OVTK" -> if (involved) {
                    ovtkAt = clock()
                    if (mine) queue("pos", "praise", 2, pb.say("pos.up", "pos" to p.position, "name" to nameOther), cooldownS = 12)
                    else queue("pos", "info", 2, pb.say("pos.down", "pos" to p.position, "name" to nameVeh), cooldownS = 12)
                }
            }
        }
    }

    private fun handlePenaltyEvent(e: GameEvent, p: Player) {
        when (e.penaltyType) {
            // Actual time penalty (4)
            4 -> {
                val sec = if (e.timeSec in 1..200) e.timeSec else (p.penaltiesSec - lastPen).takeIf { it > 0 } ?: p.penaltiesSec
                if (sec > 0) {
                    lastPen = max(lastPen, p.penaltiesSec)
                    queue("pena", "warn", 3, pb.say("pen.new", "sec" to sec), cooldownS = 5)
                }
            }
            0 -> queue("pena", "warn", 3, pb.say("pen.dt"), cooldownS = 8)
            1 -> queue("pena", "warn", 3, pb.say("pen.sg"), cooldownS = 8)
            2 -> queue("pena", "warn", 2, pb.say("pen.grid"), cooldownS = 15)
            3 -> if (p.unservedDriveThrough + p.unservedStopGo > 0) queue("serve", "warn", 2, pb.say("pit.serve"), cooldownS = 30)
            5 -> {
                // Warning only — NOT a time penalty!
                if (e.infringementType in 3..6) {
                    queue("warn", "info", 2, pb.say("warn.contact"), cooldownS = 8)
                } else if (p.warnings > lastWarn) {
                    lastWarn = p.warnings
                    queue("warn", "warn", 2, if (p.warnings >= 3) pb.say("warn.many", "n" to p.warnings) else pb.say("warn.n", "n" to p.warnings), cooldownS = 8)
                } else {
                    queue("warn", "info", 2, pb.say("warn.tracklimit"), cooldownS = 8)
                }
            }
            6 -> queue("pena", "warn", 3, pb.say("pen.dsq"), cooldownS = 10)
            in 10..15 -> {
                // Lap invalidated — handled cleanly without fabricating a 5s penalty
                queue("lapdel", "info", 2, "Lap time deleted for track limits — no penalty, stay inside the white lines.", cooldownS = 10)
            }
        }
    }

    // ---------- laps ----------

    private fun lapLogic(f: Frame, ins: Insights) {
        val p = f.p
        val r = ins.report
        if (r != null) {
            lastReport = r
            if (r.isInLap) {
                queue("lap", "info", 1, "In-lap complete. Box confirmed.", ttlS = 20)
                return
            }
            if (r.isOutLap) {
                queue("lap", "info", 1, "Out-lap complete. Push on this lap.", ttlS = 20)
                return
            }
            val time = Fmt.lap(r.lapMs)
            when {
                !r.valid -> queue("lap", "warn", 2, pb.say("lap.invalid", "lap" to r.lapNum), ttlS = 30, cooldownS = 20)
                r.isBest && r.deltaToBestMs == 0L -> queue("lap", "info", 2, pb.say("lap.ref", "time" to time, "lap" to r.lapNum), ttlS = 30)
                r.isBest -> queue("lap", "praise", 2, pb.say("lap.best", "lap" to r.lapNum, "time" to time, "gain" to "%.3f".format(abs(r.deltaToBestMs) / 1000.0)), ttlS = 30)
                r.deltaToBestMs >= 600 -> queue("lap", "info", 1, pb.say("lap.off", "lap" to r.lapNum, "time" to time, "delta" to "%.3f".format(r.deltaToBestMs / 1000.0)), ttlS = 30, cooldownS = 60)
            }
            // corner coaching: only when losing significant time
            val worst = r.corners.firstOrNull { it.cause != Cause.CLEAN && it.lossS >= 0.15f }
            if (worst != null) {
                queue("coach", "coach", 2, Coach.cornerMessage(pb, worst), ttlS = 50, cooldownS = 60)
                cue = worst; cueLap = -1
            } else cue = null
            r.corners.filter { it.consistencyM >= 28 }.maxByOrNull { it.consistencyM }?.let {
                if (rises("scatter${it.corner.idx}", it.consistencyM / 14)) queue("scatter", "coach", 1, pb.say("corner.scatter", "turn" to it.corner.name, "m" to it.consistencyM), ttlS = 60, cooldownS = 180)
            }
            // lock-ups, wheelspin, limiter
            if (r.lockups >= 2) {
                val turn = r.lockTurns.firstOrNull { it > 0 }
                queue("lock", "warn", 2, if (turn != null) pb.say("lock.front", "turn" to "Turn $turn") else pb.say("focus.braking"), ttlS = 50, cooldownS = 90)
            }
            if (r.spins >= 2) {
                val turn = r.spinTurns.firstOrNull { it > 0 }
                queue("spin", "warn", 2, if (turn != null) pb.say("spin.rear", "turn" to "Turn $turn") else pb.say("focus.traction"), ttlS = 50, cooldownS = 90)
            }
            if (r.limiterHits >= 3) queue("limiter", "coach", 1, pb.say("limiter"), cooldownS = 300)

            // consistency praise
            if (r.valid) {
                recentLaps += r.lapMs; while (recentLaps.size > 4) recentLaps.removeAt(0)
                if (recentLaps.size == 4 && (recentLaps.maxOrNull()!! - recentLaps.minOrNull()!!) <= 350) {
                    queue("consistent", "praise", 1, pb.say("lap.consistent", "n" to 4, "spread" to "%.1f".format((recentLaps.maxOrNull()!! - recentLaps.minOrNull()!!) / 1000.0)),
                        ttlS = 60, cooldownS = 360)
                }
            }
            // driving focus only when genuinely needed, every 5 laps
            focusLapCount++
            val focus = ins.focus
            if (focus != null && focusLapCount >= 5 && focus.score < 68) {
                focusLapCount = 0
                queue("focus", "coach", 1, Coach.focusMessage(pb, focus, r), ttlS = 60, cooldownS = 180)
                lastFocusKey = focus.key
            }
            ins.skills.firstOrNull { it.trend >= 10 && (skillMemory[it.key] ?: 0) < it.score }?.let {
                queue("improved", "praise", 1, pb.say("focus.improved", "label" to it.label.lowercase().replaceFirstChar { c -> c.uppercase() }, "n" to it.trend), ttlS = 60, cooldownS = 300)
            }
            ins.skills.forEach { skillMemory[it.key] = it.score }
        }

        if (p.lapNum != lastLap) {
            if (p.lapNum == 1 && f.isRace) queue("lap1", "info", 1, pb.say("lap1"), ttlS = 30)
            if (f.isRace && p.lapNum == 2 && !startChecked && gridAtStart > 0) {
                startChecked = true
                val d = gridAtStart - p.position
                if (d >= 2) queue("start", "praise", 2, pb.say("start.gain", "n" to d, "pos" to p.position), ttlS = 40)
                else if (d <= -2) queue("start", "info", 2, pb.say("start.lost", "n" to -d, "pos" to p.position), ttlS = 40)
            }
            if (f.isQuali && !p.inPit && ins.report != null && f.bests.myLap > 0 && ins.report.lapMs > f.bests.myLap * 1.1 && p.tyreSurface.average() >= 80)
                queue("push", "info", 2, pb.say("quali.push"), ttlS = 20)
            lastLap = p.lapNum
        }
    }

    /** Sector call-outs: purple sectors or major swings only, avoiding routine sector spam. */
    private fun sectors(f: Frame, ins: Insights) {
        val p = f.p
        if (p.sector == lastSector || f.p.inPit) return
        val done = p.sector              // 1 = sector 1 has just finished, 2 = sector 2 has just finished
        val t = when (done) { 1 -> p.s1Ms; 2 -> p.s2Ms; else -> 0 }
        if (done !in 1..2 || t <= 0 || p.lapInvalid) return
        val b = f.bests
        val allBest = if (done == 1) b.allS1 else b.allS2
        if (allBest > 0 && t < allBest) {
            queue("sector", "praise", 2, pb.say("sector.purple", "n" to done), ttlS = 14, cooldownS = 15)
            return
        }
        val refSector = if (done == 1) ins.refS1 else ins.refS2
        if (refSector > 0) {
            val diff = t - refSector
            if (abs(diff) >= 250) {
                val txt = if (diff < 0) pb.say("sector.up", "n" to done, "delta" to "%.2f".format(-diff / 1000.0))
                else pb.say("sector.down", "n" to done, "delta" to "%.2f".format(diff / 1000.0))
                queue("sector", if (diff < 0) "praise" else "info", 1, txt, ttlS = 14, cooldownS = 45)
            }
        }
    }

    // ---------- tyres ----------

    private fun tyres(f: Frame, ins: Insights) {
        val p = f.p
        if (p.tyreAgeLaps + 1 < lastAge || (lastAge > 0 && p.tyreAgeLaps == 0)) {
            resetPrefix("tyre"); resetPrefix("cliff"); hot = false; cold = false
            queue("fresh", "info", 2, pb.say("tyre.fresh", "compound" to Names.compoundName(p.tyreCompound)), ttlS = 40)
        }
        val wear = p.maxWear
        val w = wear.toInt()
        when {
            wear >= 80 -> if (rises("tyre.w", 80)) queue("tyrew", "warn", 3, pb.say("tyre.w80", "wear" to w))
            wear >= 70 -> if (rises("tyre.w", 70)) queue("tyrew", "warn", 2, pb.say("tyre.w70", "wear" to w))
            wear >= 60 -> if (rises("tyre.w", 60)) queue("tyrew", "warn", 2, pb.say("tyre.w60", "wear" to w))
        }
        if (ins.lapsToWear70 in 1..4 && ins.wearPerLap > 0.35f && rises("cliff", 5 - ins.lapsToWear70))
            queue("cliff", "strategy", 1, pb.say("tyre.cliff", "laps" to ins.lapsToWear70, "rate" to "%.1f".format(ins.wearPerLap)), cooldownS = 120)
        if (ins.degSPerLap >= 0.12f && ins.degConfidence > 0.5f && rises("tyre.deg", (ins.degSPerLap * 10).toInt()))
            queue("deg", "strategy", 1, pb.say("tyre.deg", "deg" to "%.2f".format(ins.degSPerLap)), cooldownS = 240)

        // balance between axles (only when notably skewed)
        val fr = p.frontWear; val rr = p.rearWear
        if (wear > 35f && abs(fr - rr) >= 14f && rises("tyre.axle", (abs(fr - rr) / 7f).toInt())) {
            if (fr > rr) queue("axle", "coach", 1, pb.say("tyre.front", "diff" to "%.0f".format(fr - rr), "front" to fr.toInt(), "rear" to rr.toInt()), cooldownS = 240)
            else queue("axle", "coach", 1, pb.say("tyre.rear", "diff" to "%.0f".format(rr - fr), "front" to fr.toInt(), "rear" to rr.toInt()), cooldownS = 240)
        }
        val dmg = p.tyreDamage.maxOrNull() ?: 0
        if (dmg >= 20 && rises("tyre.dmg", dmg / 20)) {
            val idx = p.tyreDamage.indexOf(dmg)
            queue("tyredmg", "warn", 2, pb.say("tyre.flat", "where" to listOf("rear-left", "rear-right", "front-left", "front-right")[idx]), cooldownS = 150)
        }

        // temperature windows, with hysteresis so we do not nag
        if (p.speedKph > 150 && p.lapNum >= 2) {
            val surf = p.tyreSurface.average()
            val limit = when (p.tyreCompound) { 16 -> 105; 17 -> 108; 18 -> 112; else -> 100 }
            if (surf > limit && !hot) { hot = true; queue("tyrehot", "warn", 2, pb.say("tyre.hot", "temp" to surf.toInt()), cooldownS = 180) }
            else if (surf < limit - 10) hot = false
            if (surf < 70 && surf > 20 && !cold && p.tyreAgeLaps >= 1) { cold = true; queue("tyrecold", "info", 1, pb.say("tyre.cold", "temp" to surf.toInt()), cooldownS = 200) }
            else if (surf > 82) cold = false
        }
    }

    // ---------- brakes, energy, fuel ----------

    private fun brakesAndEnergy(f: Frame, ins: Insights) {
        val p = f.p
        val bt = p.brakeTemp.maxOrNull() ?: 0
        if (bt > 1000 && rises("brake.hot", bt / 50)) queue("brakehot", "warn", 2, pb.say("brake.hot", "temp" to bt), cooldownS = 150)
        else if (bt < 800) level.remove("brake.hot")

        if (f.format == 2026) {
            if (p.overtakeAvailable && !otAvail) queue("otavail", "info", 2, pb.say("ot.avail"), cooldownS = 45, ttlS = 12)
            otAvail = p.overtakeAvailable
            val pctE = (p.ersStoreJ / 4_000_000f * 100).toInt()
            if (p.ersStoreJ > 0 && pctE < 10 && rises("batt", 1)) queue("batt", "info", 1, pb.say("batt.low26", "pct" to pctE), cooldownS = 180)
            else if (pctE > 25) level.remove("batt")
            if (p.aeroAvailable && !p.aeroStraightMode && p.speedKph > 220 && abs(p.steer) < 0.05f && p.throttle > 0.95f)
                queue("aero", "coach", 1, pb.say("aero.corner"), cooldownS = 300, ttlS = 15)
        } else {
            val pctE = (p.ersStoreJ / 4_000_000f * 100).toInt()
            if (p.ersStoreJ > 0 && pctE < 8 && rises("ers.low", 1)) queue("erslow", "info", 1, pb.say("ers.low"), cooldownS = 180)
            else if (pctE > 20) level.remove("ers.low")
            val aheadName = Names.fullDriverName(p.aheadName)
            if (pctE > 90 && p.gapAheadMs in 1..1500 && p.ersDeployMode != 3 && aheadName.isNotEmpty())
                queue("ersatk", "strategy", 2, pb.say("ers.attack", "name" to aheadName, "gap" to Fmt.gap(p.gapAheadMs)), cooldownS = 120, ttlS = 12)
            if (p.drsAllowed && p.gapAheadMs in 1..1000 && aheadName.isNotEmpty())
                queue("drs", "info", 2, pb.say("drs.range", "name" to aheadName, "gap" to Fmt.gap(p.gapAheadMs).drop(1) + " seconds"), cooldownS = 60, ttlS = 8)
        }
    }

    private fun fuel(f: Frame) {
        val p = f.p
        if (!f.isRace || f.totalLaps == 0 || p.fuelRemainingLaps <= 0f || p.lapNum < 2) return
        val margin = p.fuelRemainingLaps - f.lapsLeft
        if (margin < -0.5f && rises("fuel.short", (-margin * 2).toInt()))
            queue("fuel", "warn", 3, pb.say("fuel.short", "laps" to "%.1f".format(-margin)), cooldownS = 120)
        else if (margin > 2.5f && p.fuelMix <= 1 && rises("fuel.rich", (margin / 2).toInt()))
            queue("fuel", "info", 1, pb.say("fuel.rich", "laps" to "%.1f".format(margin)), cooldownS = 300)
        else if (margin > -0.2f && margin < 2f) level.remove("fuel.short")
    }

    // ---------- racing ----------

    private fun racing(f: Frame, ins: Insights) {
        val p = f.p
        if (!f.isRace || p.lapNum < 2) return
        val ahead = Names.fullDriverName(p.aheadName); val behind = Names.fullDriverName(p.behindName)
        val ga = p.gapAheadMs; val gb = p.gapBehindMs

        if (ahead.isNotEmpty() && ga in 1..900) {
            queue("attack", "strategy", 2, pb.say("gap.attack", "name" to ahead, "gap" to Fmt.gap(ga).drop(1) + " seconds"), cooldownS = 120, ttlS = 15)
        } else if (ahead.isNotEmpty() && ga in 1200..4500 && ins.aheadTrendS < -0.35f) {
            val laps = max(1, ((ga / 1000f) / -ins.aheadTrendS).toInt())
            queue("closing", "strategy", 1, pb.say("gap.closing", "name" to ahead, "gap" to Fmt.gap(ga).drop(1) + " seconds",
                "rate" to "%.1f".format(-ins.aheadTrendS), "laps" to laps), cooldownS = 240)
        } else if (ahead.isNotEmpty() && ga in 1..4500 && ins.aheadTrendS > 0.5f) {
            queue("pulling", "info", 1, pb.say("gap.pulling", "name" to ahead, "rate" to "%.1f".format(ins.aheadTrendS), "gap" to Fmt.gap(ga).drop(1) + " seconds"), cooldownS = 300)
        }
        if (behind.isNotEmpty() && gb in 1..800) {
            queue("defend", "strategy", 2, pb.say("gap.defend", "name" to behind, "gap" to Fmt.gap(gb).drop(1) + " seconds"), cooldownS = 120, ttlS = 12)
        } else if (behind.isNotEmpty() && gb in 801..2200 && ins.behindTrendS < -0.4f) {
            queue("defend2", "strategy", 1, pb.say("gap.defend", "name" to behind, "gap" to Fmt.gap(gb).drop(1) + " seconds"), cooldownS = 240)
        }

        // positions (an OVTK event, when we got one, already said it)
        if (lastPos != 0 && p.position != 0 && p.position != lastPos && clock() - ovtkAt > 5000 && p.lapNum >= 2) {
            if (p.position < lastPos) queue("pos", "praise", 1, pb.say("pos.up", "pos" to p.position, "name" to "him"), cooldownS = 15, ttlS = 20)
            else queue("pos", "info", 1, pb.say("pos.down", "pos" to p.position, "name" to "He"), cooldownS = 15, ttlS = 20)
        }

        // rivals around us going into the pits
        for (r in f.rows) {
            if (r.isPlayer) continue
            val old = rivalPit[r.idx] ?: 0
            rivalPit[r.idx] = r.pitStatus
            if (r.pitStatus > 0 && old == 0) {
                val rName = Names.fullDriverName(r.fullName.ifBlank { r.name })
                if (r.position == p.position - 1) queue("rivalpit", "strategy", 2, pb.say("rival.pit.ahead", "name" to rName), cooldownS = 30, ttlS = 25)
                else if (r.position == p.position + 1) queue("rivalpit", "strategy", 2, pb.say("rival.pit.behind", "name" to rName), cooldownS = 30, ttlS = 25)
            }
        }
        // lapped traffic
        f.rows.firstOrNull { it.position == p.position - 1 && !it.isPlayer && it.lap < p.lapNum }?.let {
            val bmName = Names.fullDriverName(it.fullName.ifBlank { it.name })
            queue("backmarker", "info", 1, pb.say("backmarker", "name" to bmName), cooldownS = 120, ttlS = 15)
        }
    }

    // ---------- strategy and pit lane ----------

    private fun strategy(f: Frame, ins: Insights) {
        val p = f.p
        val gain = ins.pitGainS
        val rj = ins.rejoin
        if (f.isRace && !f.isSprint && !p.inPit && f.safetyCar == 0 && gain != null && gain > 3f && rj != null && rises("pit.win", (gain / 4f).toInt()))
            queue("pitwin", "strategy", 2, pb.say("pit.window", "gain" to "%.0f".format(gain), "pos" to rj.position), cooldownS = 100)
        val scWearMin = if (f.isSprint) 60f else 25f
        if (f.isRace && f.safetyCar in 1..2 && f.lapsLeft > 4 && !p.inPit && p.maxWear >= scWearMin && rises("pit.sc", f.numCars + f.safetyCar))
            queue("pitsc", "strategy", 3, pb.say("pit.sc"), cooldownS = 30)
        if (f.safetyCar == 0) level.remove("pit.sc")
        if (p.unservedDriveThrough + p.unservedStopGo > 0 && !p.inPit && rises("pit.serve", p.unservedDriveThrough + p.unservedStopGo * 2))
            queue("serve", "warn", 2, pb.say("pit.serve"), cooldownS = 90)
        if (p.unservedDriveThrough + p.unservedStopGo == 0) level.remove("pit.serve")

        // Pit entry callouts
        if (lastPit == 0 && p.pitStatus > 0) {
            if (f.isRace) {
                queue("pitlane", "strategy", 2, "In the pit lane. Pit limiter on, ${f.pitSpeedLimit} kph.", window = false, ttlS = 10)
            } else {
                val comp = Names.compoundName(p.tyreCompound)
                queue("pitlane", "info", 2, "In the pit lane. Stint complete: ${p.tyreAgeLaps} laps on ${comp}s, wear ${p.maxWear.toInt()} percent.", window = false, ttlS = 15)
            }
        }
        // In the box
        if (lastPit == 1 && p.pitStatus == 2) {
            queue("pitbox", "info", 2, "In the box. Changing tyres, hold the brakes.", window = false, ttlS = 10)
        }

        if (p.pitLimiter && !lastPitLimiter && lastPit == 0) queue("pitin", "info", 2, pb.say("pit.in", "limit" to "${f.pitSpeedLimit} kilometres an hour"), window = false, ttlS = 10)
        if (p.pitLimiter && p.speedKph > f.pitSpeedLimit + 3 && p.speedKph > 0)
            queue("pitspeed", "warn", 3, pb.say("pit.speeding", "limit" to f.pitSpeedLimit), cooldownS = 8)

        // Pit exit callouts
        if (lastPit in 1..2 && p.pitStatus == 0) {
            if (f.isRace) {
                queue("pitexit", "info", 2, pb.say("pit.out", "pos" to p.position), window = false, ttlS = 15, cooldownS = 15)
            } else {
                queue("pitexit", "info", 2, "Pit exit clear. Push on the out-lap.", window = false, ttlS = 15, cooldownS = 15)
            }
        }
    }

    // ---------- weather ----------

    private fun weather(f: Frame) {
        if (lastWeather >= 0 && f.weather != lastWeather) {
            if (f.weather >= 3 && lastWeather < 3) queue("wx", "warn", 3, pb.say("wx.rain.now"), cooldownS = 30)
            else if (f.weather < 3 && lastWeather >= 3) queue("wx", "info", 2, pb.say("wx.dry"), cooldownS = 30)
        }
        lastWeather = f.weather
        if (f.weather < 3) {
            val rain = f.forecast.firstOrNull { it.rainPct >= 50 && it.offsetMin in 1..15 }
            if (rain != null) {
                val bucket = if (rain.offsetMin <= 3) 3 else if (rain.offsetMin <= 7) 2 else 1
                if (rises("wx.soon", bucket)) queue("wxsoon", "strategy", 2, pb.say("wx.rain.soon", "min" to rain.offsetMin, "pct" to rain.rainPct), cooldownS = 60)
            }
        } else level.remove("wx.soon")
        if (baseTrackTemp != Int.MIN_VALUE && abs(f.trackTemp - baseTrackTemp) >= 5) {
            queue("wxtemp", "info", 1, pb.say("wx.track", "temp" to f.trackTemp, "prev" to baseTrackTemp), cooldownS = 300)
            baseTrackTemp = f.trackTemp
        }
    }

    // ---------- flags, penalties, damage ----------

    private fun flagsAndDamage(f: Frame) {
        val p = f.p
        if (f.safetyCar != lastSc) {
            when (f.safetyCar) {
                1 -> queue("sc", "warn", 3, pb.say("sc.deployed"), window = false, cooldownS = 3)
                2 -> queue("sc", "warn", 3, pb.say("vsc"), window = false, cooldownS = 3)
                0 -> if (lastSc in 1..2) queue("sc", "info", 3, pb.say("sc.green"), window = false, cooldownS = 3)
            }
        }
        if (p.fiaFlag == 3) queue("yellow", "warn", 2, pb.say("flag.yellow"), cooldownS = 25, ttlS = 10)
        if (p.fiaFlag == 2) queue("blue", "info", 2, pb.say("flag.blue"), cooldownS = 25, ttlS = 12)

        if (p.penaltiesSec > lastPen) {
            val delta = p.penaltiesSec - lastPen
            queue("pensec", "warn", 3, pb.say("pen.new", "sec" to delta), cooldownS = 5)
        }
        lastPen = p.penaltiesSec
        if (p.warnings > lastWarn) {
            queue("warn", "warn", 2, if (p.warnings >= 3) pb.say("warn.many", "n" to p.warnings) else pb.say("warn.n", "n" to p.warnings), cooldownS = 8)
        }
        lastWarn = p.warnings

        val wing = maxOf(p.wingFL, p.wingFR, p.wingRear)
        if (wing >= 15 && rises("dmg.wing", wing / 15)) queue("dmgwing", "warn", 2, pb.say("dmg.wing", "pct" to wing), cooldownS = 60)
        val underbody = maxOf(p.floor, p.diffuser, p.sidepod)
        if (underbody >= 20 && rises("dmg.floor", underbody / 20)) queue("dmgfloor", "warn", 1, pb.say("dmg.floor", "pct" to underbody), cooldownS = 90)
        if (p.engineDamage >= 20 && rises("dmg.engine", p.engineDamage / 20)) queue("dmgeng", "warn", 2, pb.say("dmg.engine", "pct" to p.engineDamage), cooldownS = 90)
        if (p.gearboxDamage >= 50 && rises("dmg.gearbox", p.gearboxDamage / 20)) queue("dmgbox", "warn", 1, pb.say("dmg.gearbox", "pct" to p.gearboxDamage), cooldownS = 150)
        if (p.drsFault && rises("dmg.aero", 1)) queue("dmgaero", "warn", 2, pb.say("dmg.aero"), cooldownS = 180)
    }

    // ---------- live corner cues ----------

    private fun corners(f: Frame) {
        val s = cue ?: return
        val p = f.p
        if (!cuesEnabled || p.lapNum == cueLap || p.inPit || p.speedKph < 140) return
        val d = s.corner.distM - p.lapDistance
        if (d in 130f..260f) {
            val txt = Coach.cue(pb, s) ?: return
            cueLap = p.lapNum
            queue("cue", "coach", 2, txt, ttlS = 5, cue = true)
        }
    }

    // ---------- end of the race ----------

    private fun endgame(f: Frame) {
        val p = f.p
        if (!f.isRace || f.totalLaps < 6) return
        val left = f.lapsLeft
        val state = if (p.maxWear < 40) "fine" else if (p.maxWear < 65) "holding on" else "worn"
        if (p.lapNum != lastLap || left <= 0) return
        if (left == 5 && rises("end", 5)) queue("end", "info", 1, pb.say("laps.left", "n" to 5, "state" to state), cooldownS = 30)
        if (left == 3 && rises("end", 3)) queue("end", "info", 1, pb.say("laps.left", "n" to 3, "state" to state), cooldownS = 30)
        if (left == 1 && rises("end", 1)) queue("end", "info", 2, pb.say("last.lap"), cooldownS = 30)
    }


    // ---------- strategy calls, track notes and idle coaching tips ----------

    private val strat = Strategist(pb)
    private var tipAt = 0L
    private var tipIdx = 0
    private var planLapDone = -1
    private var lastUcLap = -10
    private var lastConsLap = 0

    private val TIPS_ALL = listOf(
        "Smooth hands. Every steering correction scrubs speed and heats the front tyres.",
        "Brake in a straight line, release progressively as you turn in. That is where the front tyre gets its grip.",
        "Look ahead to the next corner before you finish this one. Your eyes set up the exit.",
        "A late apex gives you a better exit, and the exit speed is carried down the whole straight.",
        "Use the whole track on exit, but keep a wheel on the kerb, not over the white line.",
        "Brake temperature wants to sit in the window. Too cold and you lock, too hot and the pedal goes long.",
        "Throttle application should be progressive. Squeezing is faster than stamping.",
        "Don't overlap brake and throttle. It costs time and heats the brakes for nothing.",
        "If you feel a lock-up coming, release a little and brake again. A flat spot costs more than a tenth.",
        "In traffic, keep a car length more than you'd like. Dirty air overheats the fronts quickly.",
    )
    private val TIPS_RACE = listOf(
        "Lap time is not everything. A steady pace on the tyres usually beats one fast lap and then a drop.",
        "Track position matters. If you are in a train, sometimes the stop and a clear lap is faster than following.",
        "Keep an eye on the car behind during the stop window. An undercut can cost you the place.",
        "If you get a safety car, stopping is cheap. Check the tyres and the gaps and be ready.",
        "Don't fight a car for a place you can take back later with DRS or energy. Wait for the straight.",
        "Early laps on a full tank are heavy. Be patient, the car gets quicker every lap as the fuel burns.",
        "Tyre temperature builds slowly out of the pits. Weave a little on the out lap to get heat in.",
        "Starting laps are about survival. A place on lap one is worth less than a damaged wing.",
        "When lapping a backmarker, wait for the straight. He will move over for the blue flag.",
        "Use the energy on the straights where the pass is set up, not where you already have enough speed.",
    )
    private val TIPS_QUALI = listOf(
        "On the out lap, get the tyres up to temperature, but leave a gap to the car in front before the flying lap.",
        "Don't over-push the first sector on a cold tyre. A smooth first corner is faster than a sideways one.",
        "Look at the delta. Up or down, stay calm. One bad corner doesn't mean the lap is gone.",
        "Use the brakes to bring the tyres in on the in lap. Cool them down before the next run.",
        "Track evolves, so the last runs are normally faster. Save a fresh set if you can.",
    )
    private val TIPS_PRACTICE = listOf(
        "Run a long stint and note the drop-off. That tells you the race strategy.",
        "Try different brake bias settings. A single step at the front can change the car's turn-in a lot.",
        "Make one change at a time. Otherwise you will not know what helped.",
        "Repeat the same lap. The scatter in your lap times shows what you need to work on.",
    )

    private fun extras(f: Frame, ins: Insights, now: Long) {
        val p = f.p
        // track note right after the greeting
        if (tipAt == 0L) {
            tipAt = now
            Knowledge.trackTip(Names.track(f.trackId))?.let { queue("trackTip", "info", 1, "Track note. $it", ttlS = 90) }
        }
        // undercut window (Grand Prix races only — Sprint has no mandatory pit stops)
        if (f.isRace && !f.isSprint && p.lapNum >= 4 && p.lapNum - lastUcLap >= 4 && !p.inPit) {
            val a = strat.analyse(f, ins)
            val need = a.undercutNeedS
            val ahead = strat.carAhead(f)
            if (need != null && need <= 0f && ahead != null && a.gapAheadS in 0.5f..ins.pitLossS && ins.degConfidence > 0.3f && p.tyreAgeLaps >= 6) {
                lastUcLap = p.lapNum
                val rj = ins.rejoin
                val aName = Names.fullDriverName(ahead.fullName.ifBlank { ahead.name })
                queue("undercut", "info", 2, pb.pick(
                    "Undercut window is wide open on $aName! Fresh tyres are worth ${"%.2f".format(a.freshGainPerLapS)} a lap — box this lap${rj?.let { ", you'll rejoin P${it.position}" } ?: ""}!",
                    "$aName is ${"%.1f".format(a.gapAheadS)} ahead and the numbers say undercut! Box when you're ready!",
                    "We can jump $aName in the stops! Pit loss is ${"%.0f".format(ins.pitLossS)}, we've got him covered — box this lap!"), ttlS = 30)
            }
        }
        // plan the stops once the wear rate is known (skip in Sprint unless wear is critical)
        if (f.isRace && !f.isSprint && p.lapNum >= 4 && planLapDone != p.numPitStops && ins.wearPerLap > 0.3f) {
            planLapDone = p.numPitStops
            val a = strat.analyse(f, ins)
            if (a.lapsLeft > 0) queue("plan", "info", 1, strat.stintPlan(f, ins), ttlS = 60)
        }
        // compound advice when you enter the pit lane
        if (f.isRace && p.pitStatus == 1 && lastPit == 0) queue("compound", "info", 2, strat.compound(f, ins), ttlS = 20, window = false)
        // consistency check in practice
        if (f.isPractice && p.lapNum >= lastConsLap + 5) {
            val a = strat.analyse(f, ins)
            if (a.consistencyS >= 0) { lastConsLap = p.lapNum; queue("cons", "coach", 1, strat.consistency(f, ins), ttlS = 40) }
        }
        // a short coaching tip during a quiet stretch
        if (now - tipAt > 240_000L && now - lastSpoken > 90_000L && pending.isEmpty() && !p.inPit && f.safetyCar == 0) {
            tipAt = now
            val pool = TIPS_ALL + when { f.isRace -> TIPS_RACE; f.isQuali -> TIPS_QUALI; else -> TIPS_PRACTICE }
            val tip = pool[(tipIdx++ * 7 + (now / 1000L).toInt()) % pool.size]
            queue("tip", "coach", 1, tip, ttlS = 25)
        }
    }

    // ---------- the radio director ----------

    /** Decides what is actually spoken now: urgent calls at once, the rest when the driver is on a straight. */
    private fun release(f: Frame, now: Long): List<Radio> {
        pending.removeAll { now > it.expires && it.radio.priority < 3 }
        if (pending.isEmpty()) return emptyList()
        val out = ArrayList<Radio>()
        val clear = onStraight(f)
        var spaced = now - lastSpoken >= MIN_GAP_MS
        for (pd in pending.sortedWith(compareByDescending<Pending> { it.radio.priority }.thenBy { it.radio.timeMs })) {
            val urgent = pd.radio.priority >= 3
            val ok = urgent || pd.cue || ((clear || !pd.window) && spaced)
            if (!ok) continue
            out += pd.radio.copy(timeMs = now)
            pending.remove(pd)
            if (!urgent && !pd.cue) { lastSpoken = now; spaced = false }
        }
        return out
    }

    /** Calls waiting for a safe moment to be spoken (for the UI). */
    val waiting get() = pending.size

    companion object { const val MIN_GAP_MS = 18_000L }
}
