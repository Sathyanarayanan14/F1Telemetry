package com.f1pit.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Builds real UDP packets (same byte layout as the game) so the demo mode exercises exactly the
 * same parsing path as live data, and so tests can round-trip every packet.
 */
class PacketBuilder(private val lay: Layout) {
    private var frame = 0L

    private fun header(w: Wr, id: Int, time: Float, player: Int) {
        w.u16(0, lay.format); w.u8(2, 25); w.u8(3, 1); w.u8(4, 25); w.u8(5, 1); w.u8(6, id)
        w.u64(7, 0xF1250000L); w.f32(15, time); w.u32(19, frame); w.u32(23, frame)
        w.u8(27, player); w.u8(28, 255)
    }

    fun tick() { frame++ }

    class CarIn(
        var x: Float = 0f, var z: Float = 0f, var gLat: Float = 0f, var gLong: Float = 0f,
        var speed: Int = 0, var thr: Float = 0f, var brk: Float = 0f, var steer: Float = 0f, var gear: Int = 1, var rpm: Int = 4000,
        var lastLap: Long = 0, var curLap: Long = 0, var s1: Int = 0, var s2: Int = 0, var gapAhead: Int = 0, var gapLeader: Int = 0,
        var lapDist: Float = 0f, var position: Int = 1, var lapNum: Int = 1, var sector: Int = 0, var invalid: Boolean = false,
        var tyre: Int = 17, var tyreAge: Int = 0, var wear: Float = 0f, var fuel: Float = 100f, var fuelLaps: Float = 30f,
        var ers: Float = 4_000_000f, var name: String = "Driver", var team: Int = 0, var aeroStraight: Boolean = false, var otAvail: Boolean = false,
        var surfT: Int = 95, var brakeT: Int = 600, var drs: Boolean = false,
        var pit: Int = 0, var pitStops: Int = 0,
        var wingFL: Int = 0, var wingFR: Int = 0, var wingRear: Int = 0, var floor: Int = 0,
        var diffuser: Int = 0, var sidepod: Int = 0,
        var brakeDmg: Int = 0, var tyreDmg: Int = 0, var tyreBlister: Int = 0,
        var drsFault: Boolean = false, var ersFault: Boolean = false,
        var gearboxDmg: Int = 0, var engineDmg: Int = 0,
        var mguhWear: Int = 0, var esWear: Int = 0, var ceWear: Int = 0,
        var iceWear: Int = 0, var mgukWear: Int = 0, var tcWear: Int = 0,
        var engineBlown: Boolean = false, var engineSeized: Boolean = false,
        var myTeam: Boolean = false, var liveryColorRgb: Int = 0,
    )

    fun motion(time: Float, player: Int, cars: List<CarIn>): ByteArray {
        val b = ByteArray(lay.motionSize); val w = Wr(b); header(w, PacketId.MOTION, time, player)
        cars.forEachIndexed { i, c ->
            val o = Layout.HEADER + (i * lay.motionCar)
            w.f32(o, c.x); w.f32(o + 8, c.z)
            if (lay.gForceQuantised) {
                w.i16(o + 36, (c.gLat * 1000).toInt()); w.i16(o + 38, (c.gLong * 1000).toInt())
            } else {
                w.f32(o + 36, c.gLat); w.f32(o + 40, c.gLong)
            }
        }
        return b
    }

    fun lap(time: Float, player: Int, cars: List<CarIn>): ByteArray {
        val b = ByteArray(lay.lapSize); val w = Wr(b); header(w, PacketId.LAP, time, player)
        cars.forEachIndexed { i, c ->
            val o = Layout.HEADER + i * lay.lapCar
            w.u32(o, c.lastLap); w.u32(o + 4, c.curLap)
            w.u16(o + 8, c.s1 % 60000); w.u8(o + 10, c.s1 / 60000)
            w.u16(o + 11, c.s2 % 60000); w.u8(o + 13, c.s2 / 60000)
            w.u16(o + 14, c.gapAhead % 60000); w.u8(o + 16, c.gapAhead / 60000)
            w.u16(o + 17, c.gapLeader % 60000); w.u8(o + 19, c.gapLeader / 60000)
            w.f32(o + 20, c.lapDist)
            w.u8(o + 32, c.position); w.u8(o + 33, c.lapNum); w.u8(o + 34, c.pit); w.u8(o + 35, c.pitStops); w.u8(o + 36, c.sector)
            w.u8(o + 37, if (c.invalid) 1 else 0); w.u8(o + 43, c.position); w.u8(o + 45, 2)
        }
        return b
    }

    fun participants(time: Float, player: Int, cars: List<CarIn>): ByteArray {
        val b = ByteArray(lay.partSize); val w = Wr(b); header(w, PacketId.PARTICIPANTS, time, player)
        w.u8(Layout.HEADER, cars.size)
        cars.forEachIndexed { i, c ->
            val o = Layout.HEADER + 1 + i * lay.partCar
            w.u8(o, if (i == player) 0 else 1)
            if (lay.format == 2026) {
                w.u16(o + 5, c.team); w.u8(o + 7, if (c.myTeam) 1 else 0); w.u8(o + 8, i + 1); w.str(o + 10, 32, c.name)
                if (c.liveryColorRgb != 0) {
                    w.u8(o + 47, 1)
                    w.u8(o + 48, (c.liveryColorRgb shr 16) and 0xFF)
                    w.u8(o + 49, (c.liveryColorRgb shr 8) and 0xFF)
                    w.u8(o + 50, c.liveryColorRgb and 0xFF)
                }
            } else {
                w.u8(o + 3, c.team); w.u8(o + 4, if (c.myTeam) 1 else 0); w.u8(o + 5, i + 1); w.str(o + 7, 32, c.name)
                if (c.liveryColorRgb != 0) {
                    w.u8(o + 44, 1)
                    w.u8(o + 45, (c.liveryColorRgb shr 16) and 0xFF)
                    w.u8(o + 46, (c.liveryColorRgb shr 8) and 0xFF)
                    w.u8(o + 47, c.liveryColorRgb and 0xFF)
                }
            }
        }
        return b
    }

    fun telemetry(time: Float, player: Int, cars: List<CarIn>): ByteArray {
        val b = ByteArray(lay.telSize); val w = Wr(b); header(w, PacketId.TELEMETRY, time, player)
        cars.forEachIndexed { i, c ->
            val o = Layout.HEADER + i * lay.telCar
            w.u16(o, c.speed); w.f32(o + 2, c.thr); w.f32(o + 6, c.steer); w.f32(o + 10, c.brk)
            w.i8(o + 15, c.gear); w.u16(o + 16, c.rpm); w.u8(o + 18, if (c.drs) 1 else 0)
            w.u8(o + 19, ((c.rpm - 7000) / 60).coerceIn(0, 100))
            for (k in 0 until 4) {
                w.u16(o + 22 + k * 2, c.brakeT); w.u8(o + 30 + k, c.surfT); w.u8(o + 34 + k, c.surfT - 8)
            }
            val pOff = if (lay.engineTempWide) o + 40 else o + 39
            for (k in 0 until 4) w.f32(pOff + k * 4, 23f + k * 0.2f)
        }
        return b
    }

    fun status(time: Float, player: Int, cars: List<CarIn>): ByteArray {
        val b = ByteArray(lay.statusSize); val w = Wr(b); header(w, PacketId.STATUS, time, player)
        cars.forEachIndexed { i, c ->
            val o = Layout.HEADER + i * lay.statusCar
            w.u8(o + 2, 1); w.u8(o + 3, 56)
            w.f32(o + 5, c.fuel); w.f32(o + 9, 110f); w.f32(o + 13, c.fuelLaps)
            w.u16(o + 17, 13000); w.u8(o + 22, if (c.drs) 1 else 0)
            w.u8(o + 26, c.tyre); w.u8(o + 27, c.tyreAge); w.i8(o + 28, 1)
            w.f32(o + 37, c.ers); w.u8(o + 41, 2)
            if (lay.hasHarvestLimit) w.f32(o + 50, 4_000_000f)
        }
        return b
    }

    fun damage(time: Float, player: Int, cars: List<CarIn>): ByteArray {
        val b = ByteArray(lay.damageSize); val w = Wr(b); header(w, PacketId.DAMAGE, time, player)
        cars.forEachIndexed { i, c ->
            val o = Layout.HEADER + i * lay.damageCar
            for (k in 0 until 4) {
                w.f32(o + k * 4, c.wear * (if (k >= 2) 1.15f else 1f))
                w.u8(o + 16 + k, c.tyreDmg)
                w.u8(o + 20 + k, c.brakeDmg)
                w.u8(o + 24 + k, c.tyreBlister)
            }
            w.u8(o + 28, c.wingFL); w.u8(o + 29, c.wingFR); w.u8(o + 30, c.wingRear)
            w.u8(o + 31, c.floor); w.u8(o + 32, c.diffuser); w.u8(o + 33, c.sidepod)
            w.u8(o + 34, if (c.drsFault) 1 else 0); w.u8(o + 35, if (c.ersFault) 1 else 0)
            w.u8(o + 36, c.gearboxDmg); w.u8(o + 37, c.engineDmg)
            w.u8(o + 38, c.mguhWear); w.u8(o + 39, c.esWear); w.u8(o + 40, c.ceWear)
            w.u8(o + 41, c.iceWear); w.u8(o + 42, c.mgukWear); w.u8(o + 43, c.tcWear)
            w.u8(o + 44, if (c.engineBlown) 1 else 0); w.u8(o + 45, if (c.engineSeized) 1 else 0)
        }
        return b
    }

    fun tel2(time: Float, player: Int, cars: List<CarIn>): ByteArray {
        val b = ByteArray(lay.tel2Size); val w = Wr(b); header(w, PacketId.TEL2, time, player)
        cars.forEachIndexed { i, c ->
            val o = Layout.HEADER + i * lay.tel2Car
            w.u8(o, if (c.aeroStraight) 1 else 0); w.u8(o + 1, 1); w.u8(o + 4, if (c.otAvail) 1 else 0)
        }
        return b
    }

    /** Session packet. Only the leading fields we parse are filled; the rest is zero. */
    fun session(time: Float, player: Int, trackId: Int, length: Int, laps: Int, type: Int, sc: Int, rainAtMin: Int = -1, timeLeft: Int = 0): ByteArray {
        val size = if (lay.format == 2026) Layout.SESSION_SIZE_2026 else Layout.SESSION_SIZE_2025
        val b = ByteArray(size); val w = Wr(b); header(w, PacketId.SESSION, time, player)
        val o = Layout.HEADER
        w.u8(o, 0); w.i8(o + 1, 31); w.i8(o + 2, 24); w.u8(o + 3, laps); w.u16(o + 4, length)
        w.u8(o + 6, type); w.i8(o + 7, trackId); w.u16(o + 9, timeLeft); w.u8(o + 13, 80); w.u8(o + 124, sc)
        val offs = intArrayOf(0, 5, 10, 15, 30)
        w.u8(o + 126, offs.size)
        offs.forEachIndexed { i, m ->
            val q = o + 127 + i * 8
            val rain = rainAtMin >= 0 && m >= rainAtMin
            w.u8(q, type); w.u8(q + 1, m); w.u8(q + 2, if (rain) 4 else 1); w.i8(q + 3, 31); w.i8(q + 5, 24); w.u8(q + 7, if (rain) 70 else 5)
        }
        return b
    }

    /** Session History for one car: [laps] = (lapMs, s1, s2, s3), the last entry may be the lap in progress (lapMs = 0). */
    fun history(time: Float, player: Int, car: Int, laps: List<IntArray>, stints: List<IntArray>): ByteArray {
        val b = ByteArray(1460); val w = Wr(b); header(w, PacketId.HISTORY, time, player)
        val o = Layout.HEADER
        w.u8(o, car); w.u8(o + 1, laps.size.coerceAtMost(100)); w.u8(o + 2, stints.size.coerceAtMost(8))
        laps.take(100).forEachIndexed { i, l ->
            val s = o + 7 + i * 14
            w.u32(s, l[0].toLong())
            w.u16(s + 4, l[1] % 60000); w.u8(s + 6, l[1] / 60000)
            w.u16(s + 7, l[2] % 60000); w.u8(s + 9, l[2] / 60000)
            w.u16(s + 10, l[3] % 60000); w.u8(s + 12, l[3] / 60000)
            w.u8(s + 13, if (l[0] > 0) 0x0F else 0)
        }
        stints.take(8).forEachIndexed { k, st -> val s = o + 7 + 1400 + k * 3; w.u8(s, st[0]); w.u8(s + 1, st[1]); w.u8(s + 2, st[2]) }
        return b
    }

    /** Motion Ex (player only): slip ratios [RL,RR,FL,FR] and front wheel angle in radians. */
    fun motionEx(time: Float, player: Int, slip: FloatArray, wheelAngleRad: Float): ByteArray {
        val b = ByteArray(273); val w = Wr(b); header(w, PacketId.MOTION_EX, time, player)
        val o = Layout.HEADER
        for (k in 0 until 4) w.f32(o + 64 + k * 4, slip[k])
        w.f32(o + 168, wheelAngleRad)
        return b
    }

    fun event(
        time: Float, player: Int, code: String, vehicle: Int = 0, other: Int = 0,
        penaltyType: Int = 4, infringementType: Int = 0, timeSec: Int = 5,
    ): ByteArray {
        val b = ByteArray(45); val w = Wr(b); header(w, PacketId.EVENT, time, player)
        code.toByteArray(Charsets.US_ASCII).forEachIndexed { i, v -> b[Layout.HEADER + i] = v }
        if (code == "PENA") {
            w.u8(Layout.HEADER + 4, penaltyType)
            w.u8(Layout.HEADER + 5, infringementType)
            w.u8(Layout.HEADER + 6, vehicle)
            w.u8(Layout.HEADER + 7, other)
            w.u8(Layout.HEADER + 8, timeSec)
        } else {
            w.u8(Layout.HEADER + 4, vehicle); w.u8(Layout.HEADER + 5, other)
        }
        return b
    }
}

/** A fake grid driving round a synthetic circuit. Used by the "Demo mode" and tests. */
class DemoSource(private val store: TelemetryStore, format: Int = 2026, private val numCars: Int = 20, private val laps: Int = 12) {
    private val lay = Layout.forFormat(format) ?: Layout.L2026
    private val pb = PacketBuilder(lay)

    // synthetic circuit
    private val n = 2400
    private val px = FloatArray(n); private val pz = FloatArray(n); private val cum = FloatArray(n + 1)
    private val curv = FloatArray(n)
    val trackLength: Int

    private class Sim(val idx: Int, val pace: Float) {
        var s = -idx * 18f; var v = 0f; var lap = 1; var lapStartT = 0f
        var lastLap = 0L; var s1 = 0; var s2 = 0; var wear = 0f; var fuel = 100f; var ers = 3_500_000f
        var steer = 0f; var thr = 0f; var brk = 0f; var gLat = 0f; var gLong = 0f; var gear = 1
        var sector = 0; var tyreAge = 0
        val laps = ArrayList<IntArray>()
        var pitTimer = 0f; var pitStops = 0; var compound = if (idx % 3 == 0) 16 else 17
        var lockT = 0f; var spinT = 0f; val stints = ArrayList<IntArray>()
    }
    private val sims = List(numCars) { Sim(it, 0.97f + 0.03f * ((it * 7) % 5) / 4f) }
    private var t = 0f
    private var tick = 0
    private val rng = java.util.Random(25)
    /** minutes into the session at which the forecast shows rain (demo of the weather call-outs) */
    var rainAtMin = 10
    private val names = listOf(
        "Max Verstappen", "Liam Lawson", "Lando Norris", "Oscar Piastri",
        "Charles Leclerc", "Lewis Hamilton", "George Russell", "Kimi Antonelli",
        "Fernando Alonso", "Lance Stroll", "Pierre Gasly", "Jack Doohan",
        "Carlos Sainz", "Alex Albon", "Yuki Tsunoda", "Isack Hadjar",
        "Esteban Ocon", "Oliver Bearman", "Nico Hulkenberg", "Gabriel Bortoleto",
        "Sergio Perez", "Valtteri Bottas", "Arvid Lindblad", "Franco Colapinto",
    )
    private val demoTeams2025 = intArrayOf(2, 2, 8, 8, 1, 1, 0, 0, 4, 4, 5, 5, 3, 3, 6, 6, 7, 7, 9, 9, 1, 9, 6, 5)
    private val demoTeams2026 = intArrayOf(478, 478, 484, 484, 477, 477, 476, 476, 480, 480, 481, 481, 479, 479, 482, 482, 483, 483, 485, 485, 486, 486, 482, 481)

    init {
        // lemniscate-ish closed curve with a few tight corners
        for (i in 0 until n) {
            val a = 2 * PI * i / n
            px[i] = (900 * cos(a) * (1 + 0.25 * cos(3 * a))).toFloat()
            pz[i] = (520 * sin(a) * (1 + 0.35 * sin(2 * a))).toFloat()
        }
        for (i in 0 until n) {
            val j = (i + 1) % n
            cum[i + 1] = cum[i] + sqrt((px[j] - px[i]).let { it * it } + (pz[j] - pz[i]).let { it * it })
        }
        for (i in 0 until n) {
            val a = (i - 6 + n) % n; val c = (i + 6) % n
            val ax = px[i] - px[a]; val az = pz[i] - pz[a]; val bx = px[c] - px[i]; val bz = pz[c] - pz[i]
            val cross = ax * bz - az * bx
            val la = sqrt(ax * ax + az * az); val lb = sqrt(bx * bx + bz * bz)
            curv[i] = cross / (la * lb * ((la + lb) / 2f) + 1e-3f)
        }
        trackLength = cum[n].toInt()
        // initial pose so the first packets are sane
        sims.forEach { it.v = 20f }
    }

    private fun idxAt(s: Float): Int {
        val m = ((s % trackLength) + trackLength) % trackLength
        var lo = 0; var hi = n
        while (lo < hi) { val mid = (lo + hi) / 2; if (cum[mid] <= m) lo = mid + 1 else hi = mid }
        return (lo - 1).coerceIn(0, n - 1)
    }

    private fun cornerSpeed(s: Float, grip: Float): Float {
        val k = abs(curv[idxAt(s)])
        return if (k < 1e-4f) 92f else min(92f, sqrt(48f * grip / k))
    }

    private fun targetSpeed(s: Float, grip: Float): Float {
        var best = cornerSpeed(s, grip)
        var j = 20f
        while (j <= 320f) {
            val v = sqrt(cornerSpeed(s + j, grip).let { it * it } + 2f * 40f * j)
            if (v < best) best = v
            j += 20f
        }
        return best
    }

    /** Advance the simulation by [dt] seconds and push every packet type through the store. */
    fun step(dt: Float) {
        t += dt; tick++
        pb.tick()
        for (c in sims) {
            val grip = c.pace
            val tgt = targetSpeed(c.s, grip)
            val err = tgt - c.v
            if (err < -1.5f) { c.brk = min(1f, -err / 12f); c.thr = 0f }
            else { c.brk = 0f; c.thr = (0.35f + err / 10f).coerceIn(0f, 1f) }
            val drag = 0.0012f * c.v * c.v
            val acc = c.thr * 14f - c.brk * 48f - drag
            c.v = max(8f, c.v + acc * dt)
            // random driver errors: lock-ups under heavy braking, wheelspin on exit
            if (c.lockT > 0f) c.lockT -= dt else if (c.brk > 0.8f && c.idx == 3 && rng.nextInt(260) == 0) c.lockT = 0.45f
            if (c.spinT > 0f) c.spinT -= dt else if (c.thr > 0.85f && c.v < 45f && c.idx == 3 && rng.nextInt(300) == 0) c.spinT = 0.5f
            if (c.lockT > 0f) c.v = max(8f, c.v - 6f * dt)
            // pit stop: slow in, stand still, slow out
            if (c.pitTimer > 0f) {
                c.pitTimer -= dt
                c.v = if (c.pitTimer > 3f) 0.01f else 18f
                c.thr = 0f; c.brk = 0f
            }
            val before = c.s
            c.s += (if (c.pitTimer > 3f) 0f else c.v) * dt
            val k = curv[idxAt(c.s)]
            c.steer += ((k * 260f).coerceIn(-1f, 1f) - c.steer) * min(1f, dt * 9f)
            c.gLat = c.v * c.v * k / 9.81f
            c.gLong = acc / 9.81f
            c.gear = ((c.v * 3.6f / 42f).toInt() + 1).coerceIn(1, 8)
            c.wear += dt * (0.045f + abs(c.gLat) * 0.004f) * (1f + c.tyreAge * 0.02f)
            c.fuel = max(0f, c.fuel - dt * 0.07f)
            c.ers = (c.ers + (c.brk * 90_000f - c.thr * 40_000f) * dt).coerceIn(0f, 4_000_000f)
            val lapPos = ((c.s % trackLength) + trackLength) % trackLength
            c.sector = when { lapPos < trackLength / 3f -> 0; lapPos < 2 * trackLength / 3f -> 1; else -> 2 }
            val curLapT = t - c.lapStartT
            if (c.s < 0f) { c.lapStartT = t } else if (c.sector == 1 && c.s1 == 0) c.s1 = (curLapT * 1000).toInt()
            else if (c.sector == 2 && c.s2 == 0) c.s2 = (curLapT * 1000).toInt() - c.s1
            if (c.s > 0 && (before / trackLength).toInt() < (c.s / trackLength).toInt()) {
                val total = (curLapT * 1000).toInt()
                c.lastLap = total.toLong()
                c.laps += intArrayOf(total, c.s1, c.s2, max(1, total - c.s1 - c.s2))
                c.lap++; c.lapStartT = t; c.s1 = 0; c.s2 = 0
                c.tyreAge++
                if (c.idx == 3 && c.lap == 6) {           // the demo driver boxes at the end of lap 5
                    c.pitTimer = 6f; c.pitStops++
                    c.stints += intArrayOf(c.lap - 1, c.compound, c.compound)
                    c.compound = if (c.compound == 16) 17 else 16
                    c.wear = 0f; c.tyreAge = 0
                }
            }
        }
        val order = sims.sortedByDescending { it.s }
        val posOf = HashMap<Int, Int>().also { m -> order.forEachIndexed { i, s -> m[s.idx] = i + 1 } }
        val player = 3.coerceAtMost(numCars - 1)

        val ins = sims.map { c ->
            val ci = idxAt(c.s)
            val pos = posOf[c.idx]!!
            val ahead = if (pos > 1) order[pos - 2] else null
            val gapAhead = if (ahead != null) (((ahead.s - c.s) / max(c.v, 20f)) * 1000).toInt().coerceAtLeast(1) else 0
            val gapLeader = ((order[0].s - c.s) / max(c.v, 20f) * 1000).toInt().coerceAtLeast(0)
            val lapPos = ((c.s % trackLength) + trackLength) % trackLength
            PacketBuilder.CarIn(
                x = px[ci], z = pz[ci], gLat = c.gLat, gLong = c.gLong, speed = (c.v * 3.6f).toInt(), thr = c.thr, brk = c.brk,
                steer = c.steer, gear = c.gear, rpm = 7500 + ((c.v * 3.6f) % 42f / 42f * 5200f).toInt(),
                lastLap = c.lastLap, curLap = ((t - c.lapStartT) * 1000).toLong(), s1 = c.s1, s2 = c.s2,
                gapAhead = gapAhead, gapLeader = gapLeader, lapDist = lapPos, position = pos, lapNum = c.lap, sector = c.sector,
                tyre = c.compound, tyreAge = c.tyreAge, pit = if (c.pitTimer > 0f) 1 else 0, pitStops = c.pitStops, wear = c.wear, fuel = c.fuel, fuelLaps = c.fuel / 3.2f,
                ers = c.ers, name = names[c.idx % names.size],
                team = if (lay.format == 2026) demoTeams2026[c.idx % demoTeams2026.size] else demoTeams2025[c.idx % demoTeams2025.size],
                aeroStraight = abs(c.steer) < 0.08f && c.v > 70f, otAvail = gapAhead in 1..1000,
                surfT = 88 + (c.wear * 0.5f).toInt() + (abs(c.gLat) * 3).toInt(), brakeT = 350 + (c.brk * 600).toInt() + (tick % 40), drs = gapAhead in 1..1000 && c.thr > 0.9f,
                brakeDmg = (c.lap * 2).coerceAtMost(35),
                gearboxDmg = (12 + c.lap * 2).coerceAtMost(45),
                engineDmg = (8 + c.lap).coerceAtMost(30),
                mguhWear = if (lay.format == 2025) (18 + c.lap * 2).coerceAtMost(55) else 0,
                esWear = (14 + c.lap * 2).coerceAtMost(48),
                ceWear = (10 + c.lap).coerceAtMost(35),
                iceWear = (22 + c.lap * 3).coerceAtMost(68),
                mgukWear = (16 + c.lap * 2).coerceAtMost(52),
                tcWear = (19 + c.lap * 2).coerceAtMost(58),
            )
        }
        val time = t
        val feed = { b: ByteArray -> store.ingest(b, b.size) }
        feed(pb.motion(time, player, ins))
        feed(pb.lap(time, player, ins))
        feed(pb.telemetry(time, player, ins))
        if (tick % 3 == 0) feed(pb.status(time, player, ins))
        if (lay.format == 2026) feed(pb.tel2(time, player, ins))
        val me = sims[player]
        // wheel slip: negative when locking under braking, positive on wheelspin
        val slip = FloatArray(4) { k ->
            val base = (rng.nextFloat() - 0.5f) * 0.04f
            when {
                me.lockT > 0f && k >= 2 -> -0.55f + base
                me.spinT > 0f && k < 2 -> 0.45f + base
                else -> base
            }
        }
        feed(pb.motionEx(time, player, slip, me.steer * 0.35f))
        if (tick % 30 == 1) {
            val curStint = intArrayOf(me.lap, me.compound, me.compound)
            for (c in sims) {
                val hist = ArrayList<IntArray>(c.laps).also { it += intArrayOf(0, 0, 0, 0) }
                feed(pb.history(time, player, c.idx, hist, c.stints + curStint))
            }
            feed(pb.session(time, player, 13, trackLength, laps, 15, 0, rainAtMin = rainAtMin, timeLeft = 3600))
            feed(pb.participants(time, player, ins))
            feed(pb.damage(time, player, ins))
        }
    }
}
