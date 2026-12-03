package com.f1pit.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A corner found on the reference lap, as a speed minimum with a real drop either side of it. */
data class Corner(val idx: Int, val apexBin: Int, val distM: Int, val apexKph: Int) {
    val name get() = "Turn $idx"
}

enum class Cause { BRAKED_EARLY, BRAKED_LATE, SLOW_APEX, LATE_THROTTLE, CLEAN }

/** How this lap went through one corner, compared with the reference lap. */
data class CornerStat(
    val corner: Corner,
    val lossS: Float,
    val cause: Cause,
    val dBrakeM: Int,          // + = braked later (further along the track) than the reference
    val dMinKph: Int,          // + = carried more speed through the apex
    val dThrottleM: Int,       // + = back on throttle later
    val brakeM: Int,           // where braking started on this lap, track distance (-1 = no braking)
    val consistencyM: Int,     // std-dev of brake point over recent laps (-1 = not enough data)
)

data class LapReport(
    val lapNum: Int,
    val lapMs: Long,
    val s1: Int, val s2: Int, val s3: Int,
    val valid: Boolean,
    val isBest: Boolean,
    val deltaToBestMs: Long,
    val corners: List<CornerStat>,
    val sectorDelta: List<Int>,        // ms vs the reference lap per sector (empty without a reference)
    val lockups: Int, val spins: Int,
    val lockTurns: List<Int>, val spinTurns: List<Int>,
    val overlapPct: Int,
    val steerJitter: Float,
    val limiterHits: Int,
    val isInLap: Boolean = false,
    val isOutLap: Boolean = false,
)

/**
 * Records speed / throttle / brake / elapsed time per 10 m of track for the current lap, and
 * compares each finished lap with the best valid lap: live delta, corner-by-corner analysis.
 */
class LapRecorder {
    private val binM = 10f
    private var bins = 0
    private var speed = FloatArray(0)
    private var thr = FloatArray(0)
    private var brk = FloatArray(0)
    private var tms = FloatArray(0)

    var refSpeed: FloatArray? = null; private set
    var refThr: FloatArray? = null; private set
    var refBrk: FloatArray? = null; private set
    private var refT: FloatArray? = null
    var lastSpeed: FloatArray? = null; private set
    var refMs = 0L; private set
    private var refS1 = 0; private var refS2 = 0
    var corners: List<Corner> = emptyList(); private set
    private var refStats: List<IntArray> = emptyList()      // per corner: brakeBin, minKph, thrBin
    private val brakeHist = HashMap<Int, ArrayDeque<Float>>()
    var version = 0; private set

    private var lapNum = 0
    private var lapInvalid = false
    private var lastS1 = 0; private var lastS2 = 0
    private var frames = 0; private var overlap = 0
    private var jitterSum = 0f; private var prevSteer = 0f
    private var lockEvents = 0; private var spinEvents = 0; private var limiterHits = 0
    private val lockAt = ArrayList<Float>(); private val spinAt = ArrayList<Float>()
    private var lockCool = 0; private var spinCool = 0; private var limCool = 0
    private var trackLen = 0
    private var wasInPit = false
    private var startedInPit = false

    val bestMs get() = refMs
    val binMetres get() = binM
    val binCount get() = bins

    private fun ensure(len: Int) {
        if (len <= 0) return
        val n = ceil(len / binM).toInt() + 2
        if (n != bins) { bins = n; trackLen = len; reset(); clearReference() }
    }

    private fun reset() {
        speed = FloatArray(bins) { Float.NaN }; thr = FloatArray(bins) { Float.NaN }
        brk = FloatArray(bins) { Float.NaN }; tms = FloatArray(bins) { Float.NaN }
        frames = 0; overlap = 0; jitterSum = 0f; lapInvalid = false; lastS1 = 0; lastS2 = 0
        lockEvents = 0; spinEvents = 0; limiterHits = 0; lockAt.clear(); spinAt.clear()
        wasInPit = false; startedInPit = false
    }

    fun clearReference() {
        refSpeed = null; refThr = null; refBrk = null; refT = null; refMs = 0
        corners = emptyList(); refStats = emptyList(); brakeHist.clear(); lastSpeed = null; version++
    }

    /** Elapsed-time difference to the reference lap at this point of the lap (ms, + = slower), or null. */
    fun liveDelta(p: Player): Long? {
        val rt = refT ?: return null
        if (p.currentLapMs < 1500 || p.lapDistance < 20f) return null
        val x = p.lapDistance / binM
        val i = x.toInt()
        if (i < 0 || i >= rt.size - 1) return null
        val a = rt[i]; val b = rt[i + 1]
        if (a.isNaN() || b.isNaN()) return null
        val ref = a + (b - a) * (x - i)
        return (p.currentLapMs - ref).toLong()
    }

    /** Predicted lap time if the current delta stays as it is. */
    fun predictedLap(p: Player): Long {
        val d = liveDelta(p) ?: return 0L
        return refMs + d
    }

    /** Feed one frame. Returns a report when a lap has just been completed. */
    fun update(f: Frame): LapReport? {
        ensure(f.trackLength)
        if (bins == 0) return null
        val p = f.p
        var report: LapReport? = null

        if (lapNum != 0 && p.lapNum > lapNum && p.lastLapMs > 0) {
            report = finish(p)
            reset()
            if (p.inPit || p.pitStatus > 0) startedInPit = true
        }
        if (p.lapNum != 0) lapNum = p.lapNum

        if (p.lapInvalid) lapInvalid = true
        if (p.s1Ms > 0) lastS1 = p.s1Ms
        if (p.s2Ms > 0) lastS2 = p.s2Ms
        if (p.inPit || p.pitStatus > 0) wasInPit = true
        if (p.lapDistance < 80f && (p.inPit || p.pitStatus > 0)) startedInPit = true

        val bin = (p.lapDistance / binM).toInt()
        if (bin in 0 until bins && p.speedKph > 0 && !p.inPit) {
            speed[bin] = p.speedKph.toFloat(); thr[bin] = p.throttle; brk[bin] = p.brake
            tms[bin] = p.currentLapMs.toFloat()
        }
        if (p.speedKph > 60) {
            frames++
            if (p.throttle > 0.3f && p.brake > 0.3f) overlap++
            jitterSum += abs(p.steer - prevSteer)
            // heuristics on wheel slip ratio: a locked wheel reads strongly negative, wheelspin strongly positive
            if (lockCool > 0) lockCool--; if (spinCool > 0) spinCool--; if (limCool > 0) limCool--
            val front = min(p.slip[FL], p.slip[FR])
            if (p.brake > 0.5f && front < LOCK_SLIP && lockCool == 0) { lockEvents++; lockCool = 40; lockAt += p.lapDistance }
            val rear = max(p.slip[RL], p.slip[RR])
            if (p.throttle > 0.6f && rear > SPIN_SLIP && spinCool == 0) { spinEvents++; spinCool = 40; spinAt += p.lapDistance }
            if (p.speedKph > 150 && p.rpm >= p.maxRpm * 0.985f && limCool == 0) { limiterHits++; limCool = 90 }
        }
        prevSteer = p.steer
        return report
    }

    private fun fill(a: FloatArray): FloatArray {
        val r = a.copyOf()
        var last = Float.NaN
        for (i in r.indices) { if (r[i].isNaN()) r[i] = last else last = r[i] }
        val first = r.firstOrNull { !it.isNaN() } ?: return r
        for (i in r.indices) if (r[i].isNaN()) r[i] = first else break
        return r
    }

    private fun cumTime(speedKph: FloatArray): FloatArray {
        val t = FloatArray(speedKph.size + 1)
        for (i in speedKph.indices) {
            val v = max(speedKph[i] / 3.6f, 8f)
            t[i + 1] = t[i] + binM / v
        }
        return t
    }

    private fun finish(p: Player): LapReport {
        val lapMs = p.lastLapMs
        val s3 = (lapMs - lastS1 - lastS2).toInt().coerceAtLeast(0)
        val valid = !lapInvalid
        val known = speed.count { !it.isNaN() }
        val isInLap = wasInPit || p.inPit || p.pitStatus > 0
        val isOutLap = startedInPit
        val complete = known >= bins * 0.85f && !isInLap && !isOutLap
        val sp = fill(speed); val th = fill(thr); val br = fill(brk); val tm = fill(tms)
        val rs = refSpeed; val rt = refThr; val rb = refBrk
        val deltaToBest = if (refMs > 0) lapMs - refMs else 0L

        var stats: List<CornerStat> = emptyList()
        if (complete) lastSpeed = sp
        if (complete && rs != null && rt != null && rb != null && rs.size == sp.size && corners.isNotEmpty()) {
            stats = analyse(sp, th, br, rs)
            if (valid) recordBrakePoints(stats)
        }
        val isBest = valid && complete && (refMs == 0L || lapMs < refMs)
        val secDelta = if (refMs > 0) listOf(lastS1 - refS1, lastS2 - refS2, s3 - (refMs - refS1 - refS2).toInt()) else emptyList()
        if (isBest) {
            refSpeed = sp; refThr = th; refBrk = br; refT = tm; refMs = lapMs; refS1 = lastS1; refS2 = lastS2
            val found = detectCorners(sp)
            if (found.size != corners.size) brakeHist.clear()
            corners = found
            refStats = found.map { cornerStats(it, sp, th, br) }
            version++
        }
        val overlapPct = if (frames > 0) overlap * 100 / frames else 0
        val jitter = if (frames > 0) jitterSum / frames else 0f
        return LapReport(lapNum, lapMs, lastS1, lastS2, s3, valid, isBest, deltaToBest, stats.sortedByDescending { it.lossS },
            secDelta, lockEvents, spinEvents, turnsFor(lockAt), turnsFor(spinAt), overlapPct, jitter, limiterHits,
            isInLap = isInLap, isOutLap = isOutLap)
    }

    /** Nearest corner at or just after each distance (within 300 m); 0 when it was not near a corner. */
    private fun turnsFor(at: List<Float>): List<Int> = at.map { d ->
        corners.filter { it.distM - d in -60f..300f }.minByOrNull { abs(it.distM - d) }?.idx ?: 0
    }

    val refSector1 get() = refS1
    val refSector2 get() = refS2

    // ---------- corner detection and analysis ----------

    fun detectCorners(sp: FloatArray): List<Corner> {
        val n = sp.size
        if (n < 60) return emptyList()
        val s = FloatArray(n) { i -> (sp[max(0, i - 1)] + sp[i] + sp[min(n - 1, i + 1)]) / 3f }
        val found = ArrayList<Corner>()
        for (i in 6 until n - 6) {
            var isMin = true
            for (k in max(0, i - 12)..min(n - 1, i + 12)) if (s[k] < s[i]) { isMin = false; break }
            if (!isMin) continue
            val leftMax = (max(0, i - 40) until i).maxOfOrNull { s[it] } ?: s[i]
            val rightMax = ((i + 1)..min(n - 1, i + 40)).maxOfOrNull { s[it] } ?: s[i]
            val prominence = min(leftMax, rightMax) - s[i]
            if (prominence < 25f) continue
            if (found.isNotEmpty() && i - found.last().apexBin < 10) continue
            found += Corner(found.size + 1, i, (i * binM).toInt(), s[i].toInt())
        }
        return found
    }

    /** brake start bin, min speed and throttle-back-on bin around one corner. */
    private fun cornerStats(c: Corner, sp: FloatArray, th: FloatArray, br: FloatArray): IntArray {
        val n = sp.size
        var j = c.apexBin
        var start = -1
        var gap = 0
        while (j > max(0, c.apexBin - 45)) {
            if (br[j] > 0.2f) { start = j; gap = 0 } else if (start >= 0) { gap++; if (gap > 2) break }
            j--
        }
        var minK = Int.MAX_VALUE
        for (k in max(0, c.apexBin - 5)..min(n - 1, c.apexBin + 5)) minK = min(minK, sp[k].toInt())
        var thr = -1
        for (k in c.apexBin..min(n - 1, c.apexBin + 35)) if (th[k] > 0.7f) { thr = k; break }
        return intArrayOf(start, minK, thr)
    }

    private fun analyse(sp: FloatArray, th: FloatArray, br: FloatArray, rs: FloatArray): List<CornerStat> {
        val ct = cumTime(sp); val rtm = cumTime(rs)
        val out = ArrayList<CornerStat>()
        corners.forEachIndexed { i, c ->
            val a = max(0, c.apexBin - 40); val z = min(sp.size - 1, c.apexBin + 30)
            val loss = (ct[z] - ct[a]) - (rtm[z] - rtm[a])
            val now = cornerStats(c, sp, th, br)
            val ref = refStats.getOrNull(i) ?: now
            val dBrake = if (now[0] >= 0 && ref[0] >= 0) ((now[0] - ref[0]) * binM).toInt() else 0
            val dMin = now[1] - ref[1]
            val dThr = if (now[2] >= 0 && ref[2] >= 0) ((now[2] - ref[2]) * binM).toInt() else 0
            val early = if (dBrake <= -20) -dBrake else 0
            val late = if (dBrake >= 20 && dMin <= -3) dBrake else 0
            val slow = if (dMin <= -4) -dMin * 5 else 0
            val lateT = if (dThr >= 20) dThr else 0
            val cause = when {
                loss < 0.03f -> Cause.CLEAN
                max(max(early, late), max(slow, lateT)) == 0 -> Cause.CLEAN
                early >= late && early >= slow && early >= lateT -> Cause.BRAKED_EARLY
                late >= slow && late >= lateT -> Cause.BRAKED_LATE
                slow >= lateT -> Cause.SLOW_APEX
                else -> Cause.LATE_THROTTLE
            }
            val cons = consistency(c.idx)
            out += CornerStat(c, loss, cause, dBrake, dMin, dThr, if (now[0] >= 0) (now[0] * binM).toInt() else -1, cons)
        }
        return out
    }

    private fun recordBrakePoints(stats: List<CornerStat>) {
        for (s in stats) {
            if (s.brakeM < 0) continue
            val h = brakeHist.getOrPut(s.corner.idx) { ArrayDeque() }
            h.addLast(s.brakeM.toFloat()); while (h.size > 8) h.removeFirst()
        }
    }

    private fun consistency(idx: Int): Int {
        val h = brakeHist[idx] ?: return -1
        if (h.size < 4) return -1
        val mean = h.average().toFloat()
        return sqrt(h.map { (it - mean) * (it - mean) }.average()).toInt()
    }

    /** Average brake-point scatter over all corners (m), or -1 when there is not enough data. */
    fun brakeScatter(): Int {
        val v = brakeHist.keys.map { consistency(it) }.filter { it >= 0 }
        return if (v.isEmpty()) -1 else v.average().toInt()
    }

    companion object {
        const val LOCK_SLIP = -0.30f
        const val SPIN_SLIP = 0.30f
    }
}
