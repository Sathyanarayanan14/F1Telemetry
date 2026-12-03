package com.f1pit.core

import kotlin.math.max

/**
 * Parses F1 25 UDP packets (2025 and 2026 formats) and keeps the latest state of every car.
 * Thread-safe: the UDP thread calls [ingest], the UI thread calls [snapshot].
 */
class TelemetryStore(private val clock: () -> Long = System::currentTimeMillis) {

    private class CarState {
        var name = ""; var team = 0; var raceNumber = 0; var ai = true
        var myTeam = false; var liveryColorRgb = 0
        var x = 0f; var z = 0f; var gLat = 0f; var gLong = 0f; var gVert = 0f
        // lap
        var lastLap = 0L; var curLap = 0L; var s1 = 0; var s2 = 0
        var gapAhead = 0; var gapLeader = 0
        var lapDist = 0f; var position = 0; var lapNum = 0; var pit = 0; var pitStops = 0
        var sector = 0; var invalid = false; var penalties = 0; var warnings = 0; var grid = 0
        var result = 0; var unservedDT = 0; var unservedSG = 0
        // telemetry
        var speed = 0; var thr = 0f; var brk = 0f; var steer = 0f; var gear = 0; var rpm = 0
        var drs = false; var revPct = 0; var engineTemp = 0
        var brakeT = IntArray(4); var surfT = IntArray(4); var innerT = IntArray(4); var press = FloatArray(4)
        // status
        var fuel = 0f; var fuelCap = 0f; var fuelLaps = 0f; var fuelMix = 0; var maxRpm = 13000
        var drsAllowed = false; var visTyre = 0; var tyreAge = 0; var flag = 0; var pitLimiter = false
        var ers = 0f; var ersMode = 0; var ersHarv = 0f; var ersDep = 0f; var ersLimit = 0f; var bias = 0
        // damage & wear (46-byte CarDamageData)
        var wear = FloatArray(4); var tyreDmg = IntArray(4); var brakeDmg = IntArray(4); var tyreBlister = IntArray(4)
        var wFL = 0; var wFR = 0; var wR = 0; var floor = 0; var diffuser = 0; var sidepod = 0
        var drsFault = false; var ersFault = false; var gearboxDmg = 0
        var engDmg = 0; var engWear = 0
        var mguhWear = 0; var esWear = 0; var ceWear = 0; var iceWear = 0; var mgukWear = 0; var tcWear = 0
        var engBlown = false; var engSeized = false
        // tel2
        var aeroStraight = false; var aeroAvail = false; var otAvail = false; var otActive = false; var otDist = 0
        // best times, taken from the game's session history (ms, 0 = none)
        var best = 0L; var bestS1 = 0; var bestS2 = 0; var bestS3 = 0
    }

    private val cars = Array(24) { CarState() }
    private var layout: Layout? = null
    private var format = 0
    private var unsupported = 0
    private var playerIdx = 0
    private var session = SessionState()
    private val events = ArrayDeque<GameEvent>()
    private var eventSeq = 0L
    private var lastPacketAt = 0L
    private var secondStart = 0L
    private var secondCount = 0
    private var pps = 0
    private var sessionTime = 0f
    private var sessionUid = 0L

    // player-only extras
    private var slip = FloatArray(4)
    private var frontWheelAngle = 0f
    private var myLaps: List<LapRec> = emptyList()
    private var myStints: List<Stint> = emptyList()
    private var forecast: List<Forecast> = emptyList()

    private class SessionState {
        var type = 0; var track = -1; var length = 0; var laps = 0; var weather = 0
        var trackTemp = 0; var airTemp = 0; var sc = 0; var pitLimit = 80; var timeLeft = 0
        var formula = 0; var sprintDetected = false
    }

    @Synchronized
    fun ingest(data: ByteArray, len: Int) {
        if (len < Layout.HEADER) return
        val b = Buf(data, len)
        val fmt = b.u16(0)
        val lay = Layout.forFormat(fmt)
        if (lay == null) { unsupported = fmt; return }
        unsupported = 0
        if (format != fmt) { format = fmt; layout = lay }
        val uid = b.u64(7)
        if (uid != sessionUid) { sessionUid = uid; newSession() }
        playerIdx = b.u8(27).coerceAtMost(lay.cars - 1)
        sessionTime = b.f32(15)

        val now = clock()
        lastPacketAt = now
        if (now - secondStart >= 1000) { pps = secondCount; secondCount = 0; secondStart = now }
        secondCount++

        when (b.u8(6)) {
            PacketId.MOTION -> if (len >= lay.motionSize) motion(b, lay)
            PacketId.SESSION -> session(b)
            PacketId.LAP -> if (len >= lay.lapSize) lap(b, lay)
            PacketId.EVENT -> event(b)
            PacketId.PARTICIPANTS -> if (len >= lay.partSize) participants(b, lay)
            PacketId.TELEMETRY -> if (len >= lay.telSize) telemetry(b, lay)
            PacketId.STATUS -> if (len >= lay.statusSize) status(b, lay)
            PacketId.DAMAGE -> if (len >= lay.damageSize) damage(b, lay)
            PacketId.HISTORY -> if (len >= HISTORY_SIZE) history(b)
            PacketId.MOTION_EX -> if (len >= MOTION_EX_MIN) motionEx(b)
            PacketId.TEL2 -> if (lay.format == 2026 && len >= lay.tel2Size) tel2(b, lay)
        }
    }

    /** Drop everything about the current session (used when switching between live and demo data). */
    fun reset() = newSession()

    private fun newSession() {
        events.clear()
        cars.forEach { it.best = 0; it.bestS1 = 0; it.bestS2 = 0; it.bestS3 = 0 }
        myLaps = emptyList(); myStints = emptyList(); forecast = emptyList()
    }

    private fun motion(b: Buf, l: Layout) {
        for (i in 0 until l.cars) {
            val o = Layout.HEADER + i * l.motionCar
            val c = cars[i]
            c.x = b.f32(o); c.z = b.f32(o + 8)
            if (l.gForceQuantised) {
                c.gLat = b.i16(o + 36) / 1000f; c.gLong = b.i16(o + 38) / 1000f; c.gVert = b.i16(o + 40) / 1000f
            } else {
                c.gLat = b.f32(o + 36); c.gLong = b.f32(o + 40); c.gVert = b.f32(o + 44)
            }
        }
    }

    /** Player-car-only extra motion: wheel slip ratios and the real angle of the front wheels. */
    private fun motionEx(b: Buf) {
        val o = Layout.HEADER
        for (w in 0 until 4) slip[w] = b.f32(o + 64 + w * 4)
        frontWheelAngle = Math.toDegrees(b.f32(o + 168).toDouble()).toFloat()
    }

    private fun session(b: Buf) {
        val o = Layout.HEADER
        if (b.len < o + 127) return
        session.weather = b.u8(o)
        session.trackTemp = b.i8(o + 1)
        session.airTemp = b.i8(o + 2)
        session.laps = b.u8(o + 3)
        session.length = b.u16(o + 4)
        session.type = b.u8(o + 6)
        session.track = b.i8(o + 7)
        session.formula = b.u8(o + 8)
        session.timeLeft = b.u16(o + 9)
        session.pitLimit = b.u8(o + 13)
        session.sc = b.u8(o + 124)                       // after 21 marshal zones (5 bytes each)
        val n = b.u8(o + 126).coerceAtMost(64)
        val list = ArrayList<Forecast>()
        var forecastHasQualiAfter = false
        var forecastHasSecondRace = false
        for (i in 0 until n) {
            val s = o + 127 + i * 8                       // WeatherForecastSample is 8 bytes
            if (s + 8 > b.len) break
            val sampleType = b.u8(s)
            if (sampleType in 5..9) forecastHasQualiAfter = true
            if (sampleType in 16..17) forecastHasSecondRace = true
            // 0 sessionType, 1 timeOffset(min), 2 weather, 3 trackTemp, 4 trackTempChange, 5 airTemp, 6 airTempChange, 7 rain%
            if (sampleType == session.type || session.type == 0)
                list += Forecast(b.u8(s + 1), b.u8(s + 2), b.u8(s + 7), b.i8(s + 3), b.i8(s + 5))
        }
        forecast = list

        // Detect Sprint Race even when the game emits sessionType = 15 ("Race")
        var sprint = session.type in 16..17
        if (session.type == 15) {
            val distKm = session.laps * session.length / 1000.0
            if (forecastHasQualiAfter || forecastHasSecondRace) {
                sprint = true
            } else if (format == 2025 && b.len >= Layout.SESSION_SIZE_2025) {
                val sessLen = b.u8(o + 671)
                val pitIdeal = b.u8(o + 653)
                val nWknd = b.u8(o + 703).coerceAtMost(12)
                var hasSQ = false; var raceCount = 0
                for (i in 0 until nWknd) {
                    val st = b.u8(o + 704 + i)
                    if (st in 10..14) hasSQ = true
                    if (st in 15..17) raceCount++
                }
                val shortByLen = when (sessLen) {
                    3 -> distKm in 10.0..48.0    // 25% Sprint (~25 km) vs 25% GP (~76 km)
                    4 -> distKm in 15.0..65.0    // 35% Sprint (~35 km) vs 35% GP (~107 km)
                    5 -> distKm in 20.0..92.0    // 50% Sprint (~50 km) vs 50% GP (~152 km)
                    6 -> distKm in 30.0..130.0
                    7 -> distKm in 50.0..165.0   // 100% Sprint (~100 km) vs 100% GP (~305 km)
                    else -> false
                }
                if (shortByLen || (hasSQ && raceCount >= 2 && pitIdeal == 0 && distKm < 165.0)) {
                    sprint = true
                }
            } else if (session.laps in 6..13 && distKm in 18.0..58.0) {
                // Covers 35%/50% Sprint in 2026 format where sessionType=15 (e.g. 7-lap Shanghai Sprint)
                sprint = true
            }
        }
        session.sprintDetected = sprint
    }

    private fun ms(msPart: Int, minPart: Int) = minPart * 60000 + msPart

    private fun lap(b: Buf, l: Layout) {
        for (i in 0 until l.cars) {
            val o = Layout.HEADER + i * l.lapCar
            val c = cars[i]
            c.lastLap = b.u32(o); c.curLap = b.u32(o + 4)
            c.s1 = ms(b.u16(o + 8), b.u8(o + 10))
            c.s2 = ms(b.u16(o + 11), b.u8(o + 13))
            c.gapAhead = ms(b.u16(o + 14), b.u8(o + 16))
            c.gapLeader = ms(b.u16(o + 17), b.u8(o + 19))
            c.lapDist = b.f32(o + 20)
            c.position = b.u8(o + 32); c.lapNum = b.u8(o + 33); c.pit = b.u8(o + 34); c.pitStops = b.u8(o + 35)
            c.sector = b.u8(o + 36); c.invalid = b.u8(o + 37) != 0; c.penalties = b.u8(o + 38)
            c.warnings = b.u8(o + 39)
            c.unservedDT = b.u8(o + 41); c.unservedSG = b.u8(o + 42)
            // The published spec lists m_gridPosition before m_driverStatus; a community report says the
            // two are swapped in practice. We only use it for display, so take the plausible one.
            val g1 = b.u8(o + 43); val g2 = b.u8(o + 44)
            c.grid = if (g1 in 1..l.cars) g1 else g2
            c.result = b.u8(o + 45)
        }
    }

    /** Session history of one car: every lap with sector times and validity, plus tyre stints. */
    private fun history(b: Buf) {
        val o = Layout.HEADER
        val idx = b.u8(o)
        if (idx >= cars.size) return
        val numLaps = b.u8(o + 1).coerceAtMost(100)
        val numStints = b.u8(o + 2).coerceAtMost(8)
        val laps = ArrayList<LapRec>()
        var bl = 0L; var b1 = 0; var b2 = 0; var b3 = 0
        for (i in 0 until numLaps) {
            val s = o + 7 + i * 14
            val t = b.u32(s)
            if (t <= 0) continue                          // the lap in progress has no time yet
            val flags = b.u8(s + 13)
            val s1 = ms(b.u16(s + 4), b.u8(s + 6)); val s2 = ms(b.u16(s + 7), b.u8(s + 9)); val s3 = ms(b.u16(s + 10), b.u8(s + 12))
            val rec = LapRec(i + 1, t, s1, s2, s3, flags and 1 != 0, flags and 2 != 0, flags and 4 != 0, flags and 8 != 0)
            laps += rec
            if (rec.valid && (bl == 0L || t < bl)) bl = t
            if (rec.s1Valid && s1 > 0 && (b1 == 0 || s1 < b1)) b1 = s1
            if (rec.s2Valid && s2 > 0 && (b2 == 0 || s2 < b2)) b2 = s2
            if (rec.s3Valid && s3 > 0 && (b3 == 0 || s3 < b3)) b3 = s3
        }
        val c = cars[idx]
        c.best = bl; c.bestS1 = b1; c.bestS2 = b2; c.bestS3 = b3
        if (idx == playerIdx) {
            myLaps = laps
            val st = ArrayList<Stint>()
            for (k in 0 until numStints) {
                val s = o + 7 + 1400 + k * 3
                st += Stint(b.u8(s), b.u8(s + 1), b.u8(s + 2))
            }
            myStints = st
        }
    }

    private fun participants(b: Buf, l: Layout) {
        val base = Layout.HEADER + 1
        for (i in 0 until l.cars) {
            val o = base + i * l.partCar
            val c = cars[i]
            c.ai = b.u8(o) != 0
            if (l.format == 2026) {
                c.team = b.u16(o + 5); c.myTeam = b.u8(o + 7) != 0; c.raceNumber = b.u8(o + 8); c.name = b.str(o + 10, 32)
                val numCol = b.u8(o + 47)
                c.liveryColorRgb = if (numCol > 0 && o + 50 < b.len) {
                    val r = b.u8(o + 48); val g = b.u8(o + 49); val bl = b.u8(o + 50)
                    (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
                } else 0
            } else {
                c.team = b.u8(o + 3); c.myTeam = b.u8(o + 4) != 0; c.raceNumber = b.u8(o + 5); c.name = b.str(o + 7, 32)
                val numCol = b.u8(o + 44)
                c.liveryColorRgb = if (numCol > 0 && o + 47 < b.len) {
                    val r = b.u8(o + 45); val g = b.u8(o + 46); val bl = b.u8(o + 47)
                    (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
                } else 0
            }
        }
    }

    private fun telemetry(b: Buf, l: Layout) {
        for (i in 0 until l.cars) {
            val o = Layout.HEADER + i * l.telCar
            val c = cars[i]
            c.speed = b.u16(o); c.thr = b.f32(o + 2); c.steer = b.f32(o + 6); c.brk = b.f32(o + 10)
            c.gear = b.i8(o + 15); c.rpm = b.u16(o + 16); c.drs = b.u8(o + 18) != 0; c.revPct = b.u8(o + 19)
            for (w in 0 until 4) {
                c.brakeT[w] = b.u16(o + 22 + w * 2)
                c.surfT[w] = b.u8(o + 30 + w)
                c.innerT[w] = b.u8(o + 34 + w)
            }
            c.engineTemp = if (l.engineTempWide) b.u16(o + 38) else b.u8(o + 38)
            val pOff = if (l.engineTempWide) o + 40 else o + 39
            for (w in 0 until 4) c.press[w] = b.f32(pOff + w * 4)
        }
    }

    private fun status(b: Buf, l: Layout) {
        for (i in 0 until l.cars) {
            val o = Layout.HEADER + i * l.statusCar
            val c = cars[i]
            c.fuelMix = b.u8(o + 2); c.bias = b.u8(o + 3); c.pitLimiter = b.u8(o + 4) != 0
            c.fuel = b.f32(o + 5); c.fuelCap = b.f32(o + 9); c.fuelLaps = b.f32(o + 13)
            c.maxRpm = b.u16(o + 17)
            c.drsAllowed = b.u8(o + 22) != 0
            c.visTyre = b.u8(o + 26); c.tyreAge = b.u8(o + 27); c.flag = b.i8(o + 28)
            c.ers = b.f32(o + 37); c.ersMode = b.u8(o + 41)
            c.ersHarv = b.f32(o + 42) + b.f32(o + 46)
            if (l.hasHarvestLimit) { c.ersLimit = b.f32(o + 50); c.ersDep = b.f32(o + 54) }
            else { c.ersLimit = 0f; c.ersDep = b.f32(o + 50) }
        }
    }

    private fun damage(b: Buf, l: Layout) {
        for (i in 0 until l.cars) {
            val o = Layout.HEADER + i * l.damageCar
            val c = cars[i]
            for (w in 0 until 4) {
                c.wear[w] = b.f32(o + w * 4)
                c.tyreDmg[w] = b.u8(o + 16 + w)
                c.brakeDmg[w] = b.u8(o + 20 + w)
                c.tyreBlister[w] = b.u8(o + 24 + w)
            }
            c.wFL = b.u8(o + 28); c.wFR = b.u8(o + 29); c.wR = b.u8(o + 30)
            c.floor = b.u8(o + 31); c.diffuser = b.u8(o + 32); c.sidepod = b.u8(o + 33)
            c.drsFault = b.u8(o + 34) != 0; c.ersFault = b.u8(o + 35) != 0
            c.gearboxDmg = b.u8(o + 36)
            c.engDmg = b.u8(o + 37)
            c.mguhWear = b.u8(o + 38)
            c.esWear = b.u8(o + 39)
            c.ceWear = b.u8(o + 40)
            c.iceWear = b.u8(o + 41)
            c.mgukWear = b.u8(o + 42)
            c.tcWear = b.u8(o + 43)
            c.engBlown = b.u8(o + 44) != 0
            c.engSeized = b.u8(o + 45) != 0
            c.engWear = if (l.format == 2026) {
                maxOf(c.esWear, c.ceWear, c.iceWear, c.mgukWear, c.tcWear)
            } else {
                maxOf(c.mguhWear, c.esWear, c.ceWear, c.iceWear, c.mgukWear, c.tcWear)
            }
        }
    }

    private fun tel2(b: Buf, l: Layout) {
        for (i in 0 until l.cars) {
            val o = Layout.HEADER + i * l.tel2Car
            val c = cars[i]
            c.aeroStraight = b.u8(o) == 1; c.aeroAvail = b.u8(o + 1) != 0
            c.otAvail = b.u8(o + 4) != 0; c.otActive = b.u8(o + 5) != 0; c.otDist = b.u16(o + 6)
        }
    }

    private fun event(b: Buf) {
        val o = Layout.HEADER
        if (b.len < o + 4) return
        val code = String(b.b, o, 4, Charsets.US_ASCII)
        val d = o + 4
        var veh = -1; var other = -1
        var pType = -1; var infType = -1; var timeSec = 255
        val text = when (code) {
            "SSTA" -> "Session started"
            "SEND" -> "Session ended"
            "FTLP" -> { veh = b.u8(d); "Fastest lap: ${nameOf(veh)} ${Fmt.lap((b.f32(d + 1) * 1000).toLong())}" }
            "RTMT" -> { veh = b.u8(d); "${nameOf(veh)} retired" }
            "DRSE" -> "DRS enabled"
            "DRSD" -> "DRS disabled"
            "CHQF" -> "Chequered flag"
            "RCWN" -> { veh = b.u8(d); "Race winner: ${nameOf(veh)}" }
            "PENA" -> {
                pType = b.u8(d)
                infType = b.u8(d + 1)
                veh = b.u8(d + 2)
                other = b.u8(d + 3)
                timeSec = b.u8(d + 4)
                val who = nameOf(veh)
                when (pType) {
                    0 -> "Drive-through penalty for $who"
                    1 -> "Stop-go penalty for $who"
                    2 -> "Grid penalty for $who"
                    3 -> "Penalty reminder for $who"
                    4 -> "Time penalty for $who (${if (timeSec in 1..200) "${timeSec}s" else "?"})"
                    5 -> "Warning for $who"
                    6 -> "$who disqualified"
                    in 10..15 -> "Lap invalidated for $who"
                    else -> "Stewards decision for $who (type $pType)"
                }
            }
            "SPTP" -> { veh = b.u8(d); "Speed trap ${nameOf(veh)} ${"%.0f".format(b.f32(d + 1))} km/h" }
            "STLG" -> "Start lights ${b.u8(d)}"
            "LGOT" -> "Lights out"
            "DTSV" -> { veh = b.u8(d); "${nameOf(veh)} served drive-through" }
            "SGSV" -> { veh = b.u8(d); "${nameOf(veh)} served stop-go" }
            "FLBK" -> "Flashback"
            "OVTK" -> { veh = b.u8(d); other = b.u8(d + 1); "${nameOf(veh)} overtook ${nameOf(other)}" }
            "SCAR" -> "Safety car event"
            "COLL" -> { veh = b.u8(d); other = b.u8(d + 1); "Collision ${nameOf(veh)} / ${nameOf(other)}" }
            "OVEN" -> "Overtake mode enabled"
            "OVDI" -> "Overtake mode disabled"
            else -> return
        }
        events.addLast(GameEvent(++eventSeq, code, veh, other, text, pType, infType, timeSec))
        while (events.size > 40) events.removeFirst()
    }

    private fun nameOf(i: Int): String = cars.getOrNull(i)?.name?.let { Names.fullDriverName(it) }.orEmpty().ifBlank { "the driver" }

    @Synchronized
    fun snapshot(): Frame {
        val lay = layout ?: return Frame(unsupportedFormat = unsupported, connected = false)
        val n = lay.cars
        val now = clock()
        val connected = now - lastPacketAt < 2000
        val pc = cars[playerIdx]

        fun carAtPos(pos: Int): Int? = (0 until n).firstOrNull { cars[it].position == pos && cars[it].result < 3 }
        val ahead = carAtPos(pc.position - 1)
        val behind = carAtPos(pc.position + 1)

        val rows = (0 until n).filter { cars[it].position in 1..n }.map {
            val c = cars[it]
            Row(it, c.position, Names.tla(c.name).ifBlank { "C$it" }, c.team, c.lapNum, c.gapAhead, c.gapLeader,
                c.pit, c.x, c.z, c.lapDist, c.lastLap, c.best, c.result, it == playerIdx,
                c.visTyre, c.tyreAge, c.pitStops, c.penalties, c.speed, c.name, c.myTeam, c.liveryColorRgb)
        }.sortedBy { it.position }

        // best times across the whole session, for purple / green sector colours
        var aLap = 0L; var a1 = 0; var a2 = 0; var a3 = 0
        for (i in 0 until n) {
            val c = cars[i]
            if (c.best > 0 && (aLap == 0L || c.best < aLap)) aLap = c.best
            if (c.bestS1 > 0 && (a1 == 0 || c.bestS1 < a1)) a1 = c.bestS1
            if (c.bestS2 > 0 && (a2 == 0 || c.bestS2 < a2)) a2 = c.bestS2
            if (c.bestS3 > 0 && (a3 == 0 || c.bestS3 < a3)) a3 = c.bestS3
        }
        val bests = Bests(pc.best, pc.bestS1, pc.bestS2, pc.bestS3, aLap, a1, a2, a3)

        val p = Player(
            speedKph = pc.speed, throttle = pc.thr, brake = pc.brk, steer = pc.steer, gear = pc.gear,
            rpm = pc.rpm, maxRpm = pc.maxRpm, revLightsPct = pc.revPct, drs = pc.drs,
            gLat = pc.gLat, gLong = pc.gLong, gVert = pc.gVert, slip = slip.toList(), frontWheelAngleDeg = frontWheelAngle,
            tyreSurface = pc.surfT.toList(), tyreInner = pc.innerT.toList(), tyrePressure = pc.press.toList(),
            brakeTemp = pc.brakeT.toList(), tyreWear = pc.wear.toList(), tyreDamage = pc.tyreDmg.toList(),
            tyreCompound = pc.visTyre, tyreAgeLaps = pc.tyreAge,
            fuelInTank = pc.fuel, fuelCapacity = pc.fuelCap, fuelRemainingLaps = pc.fuelLaps, fuelMix = pc.fuelMix,
            ersStoreJ = pc.ers, ersDeployMode = pc.ersMode, ersHarvestedJ = pc.ersHarv, ersDeployedJ = pc.ersDep,
            ersHarvestLimitJ = pc.ersLimit, brakeBias = pc.bias, drsAllowed = pc.drsAllowed, fiaFlag = pc.flag,
            pitLimiter = pc.pitLimiter, engineTemp = pc.engineTemp,
            aeroStraightMode = pc.aeroStraight, aeroAvailable = pc.aeroAvail,
            overtakeAvailable = pc.otAvail, overtakeActive = pc.otActive, overtakeInMetres = pc.otDist,
            position = pc.position, gridPosition = pc.grid, lapNum = pc.lapNum, lapDistance = pc.lapDist,
            sector = pc.sector, currentLapMs = pc.curLap, lastLapMs = pc.lastLap, bestLapMs = pc.best,
            s1Ms = pc.s1, s2Ms = pc.s2,
            gapAheadMs = if (ahead != null) pc.gapAhead else 0,
            gapBehindMs = if (behind != null) cars[behind].gapAhead else 0,
            gapLeaderMs = pc.gapLeader,
            aheadName = ahead?.let { Names.fullDriverName(cars[it].name) }.orEmpty(),
            behindName = behind?.let { Names.fullDriverName(cars[it].name) }.orEmpty(),
            lapInvalid = pc.invalid, penaltiesSec = pc.penalties, warnings = pc.warnings,
            unservedDriveThrough = pc.unservedDT, unservedStopGo = pc.unservedSG,
            pitStatus = pc.pit, numPitStops = pc.pitStops,
            wingFL = pc.wFL, wingFR = pc.wFR, wingRear = pc.wR, floor = pc.floor,
            diffuser = pc.diffuser, sidepod = pc.sidepod,
            brakesDamage = pc.brakeDmg.toList(), tyreBlisters = pc.tyreBlister.toList(),
            drsFault = pc.drsFault, ersFault = pc.ersFault,
            gearboxDamage = pc.gearboxDmg, engineDamage = pc.engDmg, engineWear = pc.engWear,
            mguhWear = pc.mguhWear, esWear = pc.esWear, ceWear = pc.ceWear,
            iceWear = pc.iceWear, mgukWear = pc.mgukWear, tcWear = pc.tcWear,
            engineBlown = pc.engBlown, engineSeized = pc.engSeized,
        )
        return Frame(
            connected = connected, format = format, unsupportedFormat = unsupported,
            packetsPerSec = if (connected) max(pps, 0) else 0,
            sessionType = session.type, sprintDetected = session.sprintDetected, formula = session.formula,
            trackId = session.track, trackLength = session.length,
            totalLaps = session.laps, weather = session.weather, trackTemp = session.trackTemp,
            airTemp = session.airTemp, safetyCar = session.sc, pitSpeedLimit = session.pitLimit,
            sessionTimeLeft = session.timeLeft,
            playerIdx = playerIdx, numCars = n, p = p, rows = rows, events = events.toList(),
            laps = myLaps, stints = myStints, bests = bests, forecast = forecast, time = sessionTime,
        )
    }

    companion object {
        const val HISTORY_SIZE = 1460
        const val MOTION_EX_MIN = 273
    }
}
