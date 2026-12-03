package com.f1pit.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class Skill(val key: String, val label: String, val score: Int, val detail: String, val trend: Int = 0)

data class Rejoin(
    val position: Int, val aheadName: String, val aheadGapS: Float, val behindName: String, val behindGapS: Float,
    val carsLost: Int,
)

/** Everything derived from the raw frames; recomputed every frame, cheap. */
data class Insights(
    val deltaMs: Long? = null,
    val predictedMs: Long = 0,
    val optimalMs: Long = 0,
    val report: LapReport? = null,            // non-null only on the frame in which a lap was completed
    val lastReport: LapReport? = null,
    val corners: List<Corner> = emptyList(),
    val skills: List<Skill> = emptyList(),
    val focus: Skill? = null,
    val degSPerLap: Float = 0f,               // lap-time loss per lap of tyre age, fuel-corrected
    val degConfidence: Float = 0f,
    val wearPerLap: Float = 0f,               // worst-tyre wear % per lap
    val lapsToWear70: Int = -1,
    val pitLossS: Float = 22f,
    val pitLossLearned: Boolean = false,
    val pitGainS: Float? = null,              // seconds gained by stopping now versus staying out
    val rejoin: Rejoin? = null,
    val aheadTrendS: Float = 0f,              // seconds per lap the gap ahead is changing (negative = closing)
    val behindTrendS: Float = 0f,
    val brakeScatterM: Int = -1,
    val lapVersion: Int = 0,
    val refS1: Int = 0,
    val refS2: Int = 0,
)

/** Learns what a lap costs as the tyres age, after removing the effect of the fuel burning off. */
class PaceModel {
    private class S(val age: Int, val y: Double)
    private val samples = ArrayList<S>()
    private val wear = ArrayList<Pair<Int, Float>>()
    val lapsUsed get() = samples.size

    fun reset() { samples.clear(); wear.clear() }

    fun addLap(age: Int, lapMs: Long, fuelKg: Float, valid: Boolean) {
        if (!valid || lapMs <= 0) return
        samples += S(age, lapMs / 1000.0 - FUEL_S_PER_KG * fuelKg)
        while (samples.size > 40) samples.removeAt(0)
    }

    fun addWear(age: Int, worstWear: Float) {
        if (wear.isNotEmpty() && wear.last().first == age) wear.removeAt(wear.size - 1)
        wear += age to worstWear
        while (wear.size > 40) wear.removeAt(0)
    }

    /** (seconds lost per lap of tyre age, R squared). Null until there are enough clean laps. */
    fun deg(): Pair<Float, Float>? {
        if (samples.size < 4) return null
        val sorted = samples.map { it.y }.sorted()
        val med = sorted[sorted.size / 2]
        val s = samples.filter { it.y <= med + 2.0 && it.y >= med - 3.0 }       // drop pit, SC and off-track laps
        if (s.size < 4) return null
        val mx = s.map { it.age.toDouble() }.average(); val my = s.map { it.y }.average()
        var sxx = 0.0; var sxy = 0.0; var syy = 0.0
        for (p in s) { sxx += (p.age - mx) * (p.age - mx); sxy += (p.age - mx) * (p.y - my); syy += (p.y - my) * (p.y - my) }
        if (sxx < 1e-6) return null
        val slope = sxy / sxx
        val r2 = if (syy < 1e-9) 0.0 else (sxy * sxy) / (sxx * syy)
        return slope.toFloat() to r2.toFloat()
    }

    /** Worst-tyre wear in percent per lap, by least squares over this stint (null if unknown). */
    fun wearPerLap(): Float? {
        if (wear.size < 3) return null
        val mx = wear.map { it.first.toDouble() }.average(); val my = wear.map { it.second.toDouble() }.average()
        var sxx = 0.0; var sxy = 0.0
        for (p in wear) { sxx += (p.first - mx) * (p.first - mx); sxy += (p.first - mx) * (p.second - my) }
        if (sxx < 1e-6) return null
        return (sxy / sxx).toFloat().coerceAtLeast(0f)
    }

    companion object { const val FUEL_S_PER_KG = 0.03 }
}

/** Pit-stop loss, learned from the player's own stops (in-lap + out-lap versus normal laps). */
class PitModel {
    var lossS = 22f; private set
    var learned = false; private set
    private var stops = 0
    private var stopLap = -1
    private var done = false

    fun update(f: Frame) {
        val p = f.p
        if (p.numPitStops > stops) { stops = p.numPitStops; stopLap = p.lapNum; done = false }
        if (stopLap > 0 && !done && f.laps.any { it.lap >= stopLap + 1 }) {
            val near = f.laps.filter { it.lap in (stopLap - 1)..(stopLap + 1) }
            val normal = f.laps.filter { it.lap < stopLap - 1 || it.lap > stopLap + 1 }.filter { it.valid }.map { it.ms }.sorted()
            if (near.size >= 2 && normal.size >= 3) {
                val med = normal[normal.size / 2]
                var best = 0L
                for (i in 0 until near.size - 1) best = max(best, near[i].ms + near[i + 1].ms)
                val loss = (best - 2 * med) / 1000f
                if (loss in 10f..45f) { lossS = loss; learned = true }
            }
            done = true
        }
    }

    fun rejoin(f: Frame, loss: Float = lossS): Rejoin? {
        if (!f.isRace) return null
        val me = f.me ?: return null
        val live = f.rows.filter { it.resultStatus < 3 }
        val after = me.gapLeaderMs + (loss * 1000).toInt()
        val behind = live.filter { it.position > me.position }.sortedBy { it.position }
        val passing = behind.count { it.gapLeaderMs < after }
        val pos = me.position + passing
        val ahead = if (passing > 0) behind[passing - 1] else live.firstOrNull { it.position == me.position - 1 }
        val back = behind.getOrNull(passing)
        val aheadGap = if (ahead != null) (after - ahead.gapLeaderMs) / 1000f else 0f
        val backGap = if (back != null) (back.gapLeaderMs - after) / 1000f else 0f
        return Rejoin(pos, ahead?.name.orEmpty(), if (passing > 0) aheadGap else (ahead?.let { me.gapAheadMs / 1000f + loss } ?: 0f),
            back?.name.orEmpty(), backGap, passing)
    }
}

/** Tracks habits over recent laps and picks the weakest area to work on. */
class StyleProfile {
    private class L(val overlap: Int, val jitter: Float, val locks: Int, val spins: Int, val limiter: Int, val ms: Long, val valid: Boolean, val scatter: Int)
    private val laps = ArrayList<L>()
    val lapCount get() = laps.size

    fun add(r: LapReport, scatterM: Int) {
        laps += L(r.overlapPct, r.steerJitter, r.lockups, r.spins, r.limiterHits, r.lapMs, r.valid, scatterM)
        while (laps.size > 24) laps.removeAt(0)
    }

    fun reset() = laps.clear()

    private fun skillSet(win: List<L>): Map<String, Int> {
        val m = LinkedHashMap<String, Int>()
        m["overlap"] = (100 - win.map { it.overlap }.average() * 9).toInt().coerceIn(0, 100)
        m["steering"] = (100 - (win.map { it.jitter.toDouble() }.average() / 0.02) * 55).toInt().coerceIn(0, 100)
        m["braking"] = (100 - win.map { it.locks }.average() * 30).toInt().coerceIn(0, 100)
        m["traction"] = (100 - win.map { it.spins }.average() * 25).toInt().coerceIn(0, 100)
        val times = win.filter { it.valid }.map { it.ms / 1000.0 }
        if (times.size >= 3) {
            val mean = times.average()
            val sd = sqrt(times.map { (it - mean) * (it - mean) }.average())
            m["consistency"] = (100 - sd * 45).toInt().coerceIn(0, 100)
        }
        val sc = win.map { it.scatter }.filter { it >= 0 }
        if (sc.isNotEmpty()) m["repeat"] = (100 - sc.average() * 3.5).toInt().coerceIn(0, 100)
        return m
    }

    fun skills(): List<Skill> {
        if (laps.size < 2) return emptyList()
        val recent = laps.takeLast(min(6, laps.size))
        val now = skillSet(recent)
        val prev = if (laps.size >= 8) skillSet(laps.subList(max(0, laps.size - 12), laps.size - 6)) else emptyMap()
        fun sk(key: String, label: String, detail: (Int) -> String): Skill? {
            val v = now[key] ?: return null
            return Skill(key, label, v, detail(v), prev[key]?.let { v - it } ?: 0)
        }
        return listOfNotNull(
            sk("overlap", "Pedal discipline") { "throttle and brake overlap about ${recent.map { it.overlap }.average().toInt()}% of the lap" },
            sk("steering", "Steering smoothness") { "average correction ${"%.3f".format(recent.map { it.jitter }.average())} per sample" },
            sk("braking", "Brake control") { "${"%.1f".format(recent.map { it.locks }.average())} front lock-ups per lap" },
            sk("traction", "Traction") { "${"%.1f".format(recent.map { it.spins }.average())} wheelspin moments per lap" },
            sk("consistency", "Lap consistency") { "lap-time spread over the last laps" },
            sk("repeat", "Brake point repeatability") { "braking points scatter by about ${recent.map { it.scatter }.filter { s -> s >= 0 }.average().toInt()} m" },
        )
    }

    fun focus(): Skill? = if (laps.size < 3) null else skills().filter { it.score < 85 }.minByOrNull { it.score }
}

/** One object that turns raw frames into everything the UI and engineer need to know. */
class Analyst {
    val recorder = LapRecorder()
    val pace = PaceModel()
    val pit = PitModel()
    val style = StyleProfile()

    private var last = Insights()
    private var lastReport: LapReport? = null
    private var lastAge = 0
    private var fuelAtLapStart = 0f
    private var lapSeen = 0
    private var aheadName = ""; private var behindName = ""
    private val aheadSamples = ArrayList<Pair<Float, Int>>()
    private val behindSamples = ArrayList<Pair<Float, Int>>()
    private var avgLapS = 90f

    private fun trend(samples: ArrayList<Pair<Float, Int>>, t: Float, gap: Int, name: String, prev: String): Float {
        if (name != prev || gap <= 0) { samples.clear(); if (gap > 0) samples += t to gap; return 0f }
        samples += t to gap
        while (samples.size > 1 && t - samples.first().first > 12f) samples.removeAt(0)
        if (samples.size < 2) return 0f
        val dt = samples.last().first - samples.first().first
        if (dt < 4f) return 0f
        val perSec = (samples.last().second - samples.first().second) / 1000f / dt
        return perSec * avgLapS
    }

    fun update(f: Frame): Insights {
        if (!f.connected) return last
        val p = f.p
        val report = recorder.update(f)
        pit.update(f)

        if (p.tyreAgeLaps + 1 < lastAge) { pace.reset() }
        lastAge = p.tyreAgeLaps
        if (p.lapNum != lapSeen) { fuelAtLapStart = p.fuelInTank; lapSeen = p.lapNum }

        var scatter = -1
        if (report != null) {
            lastReport = report
            if (report.lapMs > 0 && report.valid) avgLapS = report.lapMs / 1000f
            scatter = recorder.brakeScatter()
            style.add(report, scatter)
            pace.addLap(p.tyreAgeLaps, report.lapMs, fuelAtLapStart, report.valid && !p.inPit)
            pace.addWear(p.tyreAgeLaps, p.maxWear)
        }

        val aT = trend(aheadSamples, f.time, p.gapAheadMs, p.aheadName, aheadName)
        val bT = trend(behindSamples, f.time, p.gapBehindMs, p.behindName, behindName)
        aheadName = p.aheadName; behindName = p.behindName

        val deg = pace.deg()
        val wpl = pace.wearPerLap() ?: 0f
        val toWear = if (wpl > 0.2f && p.maxWear < 70f) ((70f - p.maxWear) / wpl).toInt() else if (p.maxWear >= 70f) 0 else -1
        val degS = deg?.first ?: 0f
        var gain: Float? = null
        if (f.isRace && f.totalLaps > 0 && deg != null && deg.second > 0.35f && degS > 0.015f) {
            gain = degS * p.tyreAgeLaps * f.lapsLeft - pit.lossS
        }
        last = Insights(
            deltaMs = recorder.liveDelta(p), predictedMs = recorder.predictedLap(p), optimalMs = f.bests.optimal,
            report = report, lastReport = lastReport, corners = recorder.corners,
            skills = style.skills(), focus = style.focus(),
            degSPerLap = degS, degConfidence = deg?.second ?: 0f, wearPerLap = wpl, lapsToWear70 = toWear,
            pitLossS = pit.lossS, pitLossLearned = pit.learned, pitGainS = gain, rejoin = pit.rejoin(f),
            aheadTrendS = aT, behindTrendS = bT, brakeScatterM = recorder.brakeScatter(), lapVersion = recorder.version,
            refS1 = recorder.refSector1, refS2 = recorder.refSector2,
        )
        return last
    }

    fun reset() { recorder.clearReference(); pace.reset(); style.reset(); lastReport = null; last = Insights() }

}
