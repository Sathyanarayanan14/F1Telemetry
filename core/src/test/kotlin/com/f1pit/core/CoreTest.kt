package com.f1pit.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.math.abs

class CoreTest {

    @Test
    fun packetSizesMatchPublishedSpec() {
        // Sizes published in the EA "F1 25: 2026 Season Pack" UDP spec
        val l = Layout.L2026
        assertEquals(1325, l.motionSize); assertEquals(1399, l.lapSize); assertEquals(1448, l.telSize)
        assertEquals(1445, l.statusSize); assertEquals(1133, l.damageSize); assertEquals(1470, l.partSize)
        assertEquals(269, l.tel2Size)
        // Sizes published for the original F1 25 format
        val o = Layout.L2025
        assertEquals(1349, o.motionSize); assertEquals(1285, o.lapSize); assertEquals(1352, o.telSize)
        assertEquals(1239, o.statusSize); assertEquals(1041, o.damageSize); assertEquals(1284, o.partSize)
    }

    private fun run(format: Int, seconds: Int, onFrame: (Frame, Int) -> Unit = { _, _ -> }): Frame {
        val store = TelemetryStore()
        val demo = DemoSource(store, format)
        var last = Frame()
        for (i in 0 until seconds * 30) {
            demo.step(1f / 30f)
            last = store.snapshot()
            onFrame(last, i)
        }
        return last
    }

    @Test
    fun demoRoundTrip2026() {
        val f = run(2026, 20)
        assertTrue(f.connected); assertEquals(2026, f.format)
        assertEquals(20, f.rows.size)
        assertEquals(13, f.trackId); assertTrue(f.trackLength in 3000..9000, "track length ${f.trackLength}")
        assertTrue(f.p.speedKph in 40..380, "speed ${f.p.speedKph}")
        assertTrue(f.p.position in 1..20)
        assertTrue(f.p.tyreWear.all { it > 0f }, "wear ${f.p.tyreWear}")
        assertTrue(f.rows.all { it.name.length == 3 })
        assertTrue(f.p.gLat in -8f..8f)
        assertTrue(f.p.ersStoreJ > 0f)
        assertEquals(setOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20), f.rows.map { it.position }.toSet())
    }

    @Test
    fun demoRoundTrip2025() {
        val f = run(2025, 20)
        assertTrue(f.connected); assertEquals(2025, f.format)
        assertEquals(20, f.rows.size)
        assertTrue(f.p.speedKph in 40..380)
        assertTrue(f.p.tyrePressure.all { it in 20f..30f }, "pressure ${f.p.tyrePressure}")   // verifies the 2025 pressure offset
        assertTrue(f.p.gLat in -8f..8f)
    }

    @Test
    fun gapsAheadAndBehindComeFromNeighbours() {
        val f = run(2026, 30)
        if (f.p.position > 1) assertTrue(f.p.gapAheadMs > 0 && f.p.aheadName.isNotEmpty())
        if (f.p.position < f.rows.size) assertTrue(f.p.gapBehindMs > 0 && f.p.behindName.isNotEmpty())
    }

    @Test
    fun unsupportedFormatIsReportedNotCrashed() {
        val store = TelemetryStore()
        val bad = ByteArray(1400); Wr(bad).u16(0, 2024)
        store.ingest(bad, bad.size)
        assertEquals(2024, store.snapshot().unsupportedFormat)
        store.ingest(ByteArray(10), 10)    // truncated datagram
    }

    @Test
    fun truncatedPacketsAreIgnored() {
        val store = TelemetryStore()
        val demo = DemoSource(store, 2026)
        demo.step(0.03f)
        val pb = PacketBuilder(Layout.L2026)
        val full = pb.telemetry(0f, 0, emptyList())
        store.ingest(full, full.size / 2)
        store.snapshot()
    }

    private class Rig(format: Int = 2026) {
        var now = 0L
        val store = TelemetryStore()
        val demo = DemoSource(store, format)
        val analyst = Analyst()
        val eng = RaceEngineer({ now })
        val radios = mutableListOf<Radio>()
        var last = Frame(); var ins = Insights(); var maxLap = 0
        fun run(seconds: Int) {
            for (i in 0 until seconds * 30) {
                demo.step(1f / 30f); now += 33
                last = store.snapshot()
                ins = analyst.update(last)
                radios += eng.update(last, ins)
                maxLap = maxOf(maxLap, last.p.lapNum)
            }
        }
    }

    @Test
    fun lapsAreRecordedAndEngineerSpeaks() {
        val r = Rig(); r.run(260)
        assertTrue(r.maxLap >= 3, "player completed laps: ${r.maxLap}")
        val rep = r.analyst.recorder.let { r.ins.lastReport }
        assertNotNull(rep)
        assertTrue(rep.lapMs in 40_000..200_000, "lap ${rep.lapMs}")
        assertTrue(rep.s1 > 0 && rep.s2 > 0 && rep.s3 > 0, "sectors ${rep.s1} ${rep.s2} ${rep.s3}")
        assertTrue(r.radios.isNotEmpty(), "engineer said nothing")
        assertTrue(r.analyst.recorder.bestMs > 0)
    }

    @Test
    fun historyAndMotionExAreParsed() {
        val r = Rig(); r.run(120)
        assertTrue(r.last.laps.isNotEmpty(), "history laps ${r.last.laps.size}")
        assertTrue(r.last.laps.all { it.ms in 40_000..200_000 }, "lap times ${r.last.laps.map { it.ms }}")
        assertTrue(r.last.bests.myLap > 0 && r.last.bests.allLap > 0 && r.last.bests.allLap <= r.last.bests.myLap)
        assertTrue(r.last.bests.optimal in 1..r.last.bests.myLap)
        assertTrue(r.last.stints.isNotEmpty())
        assertEquals(4, r.last.p.slip.size)
        assertTrue(abs(r.last.p.frontWheelAngleDeg) <= 40f, "wheel angle ${r.last.p.frontWheelAngleDeg}")
    }

    @Test
    fun forecastIsParsed() {
        val r = Rig(); r.run(5)
        assertTrue(r.last.forecast.isNotEmpty(), "forecast")
        assertTrue(r.last.forecast.any { it.rainPct >= 50 } && r.last.forecast.any { it.rainPct < 20 })
        assertEquals(80, r.last.pitSpeedLimit)
    }

    @Test
    fun pitStopIsDetectedAndPitLossLearned() {
        val r = Rig(); r.run(330)
        assertTrue(r.last.p.numPitStops >= 1, "stops ${r.last.p.numPitStops}")
        assertTrue(r.ins.pitLossS in 5f..60f, "pit loss ${r.ins.pitLossS}")
        assertTrue(r.ins.rejoin == null || r.ins.rejoin!!.position in 1..20)
    }

    @Test
    fun liveDeltaAppearsOnceAReferenceLapExists() {
        val r = Rig(); r.run(40)
        assertTrue(r.ins.deltaMs == null || abs(r.ins.deltaMs!!) < 100_000)
        r.run(150)
        assertNotNull(r.ins.deltaMs, "no live delta after reference lap")
        assertTrue(r.ins.predictedMs in 40_000..200_000, "predicted ${r.ins.predictedMs}")
        assertTrue(r.ins.corners.isNotEmpty(), "no corners detected")
    }

    @Test
    fun tyreRegressionRecoversASyntheticSlope() {
        val m = PaceModel()
        // lap time = 90 s + 0.12 s per lap of tyre age - 0.03 s per kg of fuel burned
        for (age in 0 until 10) {
            val fuel = 100f - age * 1.6f
            m.addLap(age, ((90.0 + 0.12 * age + PaceModel.FUEL_S_PER_KG * (fuel - 100f) + 0.0) * 1000 + 3000).toLong(), fuel, true)
        }
        val (slope, r2) = m.deg() ?: error("no fit")
        assertTrue(abs(slope - 0.12f) < 0.02f, "slope $slope")
        assertTrue(r2 > 0.9f, "r2 $r2")
    }

    @Test
    fun intentClassifierGeneralises() {
        val model = IntentModel.pretrained()
        val held = listOf(
            Intent.TYRES to "how do the tyres look", Intent.TYRES to "what's the state of my tires",
            Intent.TYRE_LIFE to "how many laps can these tyres still do", Intent.TYRE_LIFE to "when will the tires fall off",
            Intent.FUEL to "is the fuel ok", Intent.FUEL to "how much fuel is left",
            Intent.GAP_AHEAD to "how far is the car in front", Intent.GAP_AHEAD to "what is the gap to the car ahead",
            Intent.GAP_BEHIND to "how far is the car behind", Intent.GAP_BEHIND to "who is behind me right now",
            Intent.POSITION to "what position am I", Intent.POSITION to "where am I running",
            Intent.LAP_TIME to "what was my last lap", Intent.LAP_TIME to "what's my best lap time",
            Intent.SECTORS to "what are my sector times", Intent.SECTORS to "what is my optimal lap",
            Intent.PIT_NOW to "should I pit now", Intent.PIT_NOW to "when should I box",
            Intent.PIT_REJOIN to "where would I rejoin after a stop", Intent.PIT_REJOIN to "how much do we lose in the pits",
            Intent.WEATHER to "is it going to rain", Intent.WEATHER to "what's the weather forecast",
            Intent.DAMAGE to "how is the damage", Intent.DAMAGE to "is my front wing ok",
            Intent.ENERGY to "how is the ERS", Intent.ENERGY to "how much battery do I have",
            Intent.IMPROVE to "how can I go faster", Intent.IMPROVE to "where am I losing time",
            Intent.CORNERS to "which corner am I slowest in", Intent.CORNERS to "how are my braking points",
            Intent.BRAKES to "are the brakes too hot", Intent.BRAKES to "what brake bias should I use",
            Intent.PENALTY to "do I have a penalty", Intent.PENALTY to "how many track limit warnings",
            Intent.LAPS_LEFT to "how many laps are left", Intent.LAPS_LEFT to "how many laps to go",
            Intent.SAFETY_CAR to "is there a safety car", Intent.SAFETY_CAR to "what flag is out",
            Intent.PUSH_OR_SAVE to "should I push to close the gap", Intent.PUSH_OR_SAVE to "can I catch the car ahead",
            Intent.UNDERCUT to "is the undercut on", Intent.UNDERCUT to "can I undercut him",
            Intent.STAY_OUT to "can I stay out longer", Intent.STAY_OUT to "can I make it to the end without stopping",
            Intent.DEFEND to "should I defend or let him by", Intent.ATTACK to "how do I overtake the car ahead",
            Intent.TYRE_MANAGE to "how do I save my tyres", Intent.FUEL_SAVE to "do I need to save fuel",
            Intent.ERS_PLAN to "when should I deploy the battery", Intent.COMPOUND to "which tyre should I take next",
            Intent.RACE_PACE to "am I faster than the car in front", Intent.STINT_PLAN to "how many stops do I need",
            Intent.FASTEST_LAP to "who has the fastest lap", Intent.CONSISTENCY to "how consistent are my laps",
            Intent.TRACK_TIPS to "where can I overtake on this track",
            Intent.RADIO_CHECK to "radio check", Intent.THANKS to "thanks", Intent.THANKS to "copy that",
        )
        val wrong = held.filter { model.classify(it.second).first != it.first }
        val acc = 1f - wrong.size.toFloat() / held.size
        assertTrue(acc >= 0.9f, "accuracy $acc, wrong: ${wrong.map { it.second to model.classify(it.second).first }}")
        assertEquals(Intent.UNKNOWN, model.classify("purple elephants dancing quietly").first)
    }

    @Test
    fun advisorAnswersFromFacts() {
        val r = Rig(); r.run(120)
        val adv = Advisor(r.eng.pb)
        val tyres = adv.answer("how are my tyres?", r.last, r.ins)
        assertEquals(Intent.TYRES, tyres.intent)
        assertTrue(tyres.text.isNotBlank())
        for (q in listOf("what are the gaps ahead", "how's the fuel", "should I box?", "any rain coming", "how can I improve", "which corner am I losing time")) {
            val a = adv.answer(q, r.last, r.ins)
            assertTrue(a.text.isNotBlank(), "empty answer to $q (${a.intent})")
        }
        val dr = r.last.rows.first { !it.isPlayer }
        assertNotNull(adv.answer("how far is ${dr.fullName.split(' ').last()}", r.last, r.ins).driver)
    }

    @Test
    fun groundingGuardRejectsInventedNumbers() {
        val adv = Advisor(Phrasebook())
        val facts = "Front tyres 41 percent worn, gap ahead 1.8 seconds, 6 laps to go"
        assertTrue(adv.grounded("Gap ahead is 1.8, fronts at 41.", facts))
        assertTrue(!adv.grounded("Gap ahead is 3.4 seconds.", facts))
        assertTrue(!adv.grounded("", facts))
    }

    @Test
    fun phrasebookDoesNotRepeatImmediately() {
        val pb = Phrasebook(5)
        val keys = listOf("tyre.fresh", "lap.best", "lock.warn").filter { pb.has(it) }
        assertTrue(keys.isNotEmpty())
        for (k in keys) {
            var prev = ""
            repeat(25) { val s = pb.say(k, "compound" to "Soft", "time" to "1:30.0", "delta" to "0.2", "n" to 1, "turn" to 4); assertTrue(s != prev, "repeated '$s' for $k"); prev = s }
        }
    }

    @Test
    fun everyPhraseKeyHasEnoughVariety() {
        val pb = Phrasebook()
        val thin = Phrasebook.LINES.filter { it.value.size < 2 && !it.key.startsWith("ans.") }.keys   // ans.* are fact-bearing answer templates
        assertTrue(thin.size <= 6, "keys with a single wording: $thin")
    }

    @Test
    fun engineerDoesNotSpamAndSpeaksOnlyWhenAllowed() {
        val r = Rig(); r.run(200)
        val times = r.radios.map { it.timeMs }.sorted()
        val gaps = times.zipWithNext { a, b -> b - a }
        assertTrue(gaps.count { it < 1500 } <= 3, "too many near-simultaneous calls: ${gaps.count { it < 1500 }}")
        val texts = r.radios.map { it.text }
        val dupes = texts.groupBy { it }.filter { it.value.size > 3 }
        assertTrue(dupes.isEmpty(), "repeated lines: ${dupes.keys}")
    }

    @Test
    fun collisionEventTriggersRadio() {
        val r = Rig(); r.run(2)
        val pb = PacketBuilder(Layout.L2026)
        val ev = pb.event(1f, 3, "COLL", 3, 5)
        r.store.ingest(ev, ev.size)
        r.now += 20_000
        val f = r.store.snapshot()
        val out = ArrayList<Radio>()
        repeat(5) { r.now += 100; out += r.eng.update(f, r.analyst.update(f)) }
        assertTrue(out.any { it.topic == "coll" }, "radio: ${out.map { it.topic }}")
    }

    @Test
    fun glossaryAndTrackNotes() {
        assertTrue(Knowledge.lookup("what is an undercut?")!!.contains("pit"))
        assertTrue(Knowledge.lookup("explain DRS")!!.contains("wing"))
        assertNull(Knowledge.lookup("how are my tyres"))
        assertNotNull(Knowledge.trackTip("Suzuka"))
        assertTrue(Knowledge.GLOSSARY.size >= 40)
    }

    @Test
    fun strategyQuestionsGetReasonedAnswers() {
        val r = Rig(); r.run(200)
        val adv = Advisor(r.eng.pb)
        val qs = listOf("should I push to catch him", "can I undercut", "can I stay out", "should I defend", "how do I overtake", "how do I save my tyres",
            "do I need to save fuel", "how should I use the ers", "which tyre next", "am I faster than the car in front", "how many stops do I need",
            "who has the fastest lap", "how consistent am I", "tips for this track", "what is trail braking")
        for (q in qs) {
            val a = adv.answer(q, r.last, r.ins)
            assertTrue(a.text.length > 15, "short answer to '$q': ${a.text}")
            assertTrue(a.intent != Intent.UNKNOWN, "'$q' unknown")
        }
        assertTrue(adv.factSheet(r.last, r.ins).contains("Pit loss"))
    }

    @Test
    fun engineerGivesExtraCallsAndTips() {
        val r = Rig(); r.run(400)
        val topics = r.radios.map { it.topic }.toSet()
        assertTrue("trackTip" in topics, "topics $topics")
        assertTrue(r.radios.map { it.text }.toSet().size >= 12, "variety ${r.radios.size}")
    }

    @Test
    fun penaltyWarningAndInvalidationDoNotEmitFiveSecondPenalty() {
        val r = Rig(2026)
        r.run(10)
        val pb = PacketBuilder(Layout.L2026)

        fun sendPena(penaltyType: Int, infringementType: Int, timeSec: Int): List<Radio> {
            r.radios.clear()
            r.now += 15_000
            val ev = pb.event(r.last.time + 0.1f, 3, "PENA", vehicle = 3, other = 2, penaltyType = penaltyType, infringementType = infringementType, timeSec = timeSec)
            r.store.ingest(ev, ev.size)
            r.run(10)
            return r.radios.toList()
        }

        // 1. Contact warning (penaltyType=5, infringementType=4, timeSec=255) -> NO time penalty call
        val contactOut = sendPena(penaltyType = 5, infringementType = 4, timeSec = 255)
        assertTrue(contactOut.any { it.topic == "warn" }, "expected warning call, got $contactOut")
        assertTrue(contactOut.none { it.topic == "pena" || it.text.contains("5 sec", ignoreCase = true) }, "false 5s penalty: $contactOut")

        // 2. Track limit warning (penaltyType=5, infringementType=25, timeSec=255) -> NO time penalty call
        val tlOut = sendPena(penaltyType = 5, infringementType = 25, timeSec = 255)
        assertTrue(tlOut.any { it.topic == "warn" }, "expected track-limit warning call, got $tlOut")
        assertTrue(tlOut.none { it.topic == "pena" || it.text.contains("5 sec", ignoreCase = true) }, "false 5s penalty: $tlOut")

        // 3. Lap invalidated (penaltyType=10, timeSec=255) -> NO time penalty call
        val invOut = sendPena(penaltyType = 10, infringementType = 0, timeSec = 255)
        assertTrue(invOut.any { it.topic == "lapdel" && it.text.contains("deleted", ignoreCase = true) }, "expected lap deleted msg, got $invOut")
        assertTrue(invOut.none { it.topic == "pena" }, "false penalty topic: $invOut")

        // 4. Real 5s time penalty (penaltyType=4, timeSec=5) -> DOES announce 5-second penalty
        val realPenOut = sendPena(penaltyType = 4, infringementType = 1, timeSec = 5)
        assertTrue(realPenOut.any { it.topic == "pena" && it.text.contains("5") }, "expected 5s penalty call, got $realPenOut")
    }

    @Test
    fun carDamageAllComponentsRoundTrip2025And2026() {
        for (format in listOf(2025, 2026)) {
            val lay = Layout.forFormat(format)!!
            val pb = PacketBuilder(lay)
            val store = TelemetryStore()
            val car = PacketBuilder.CarIn(
                wear = 22f,
                wingFL = 14, wingFR = 31, wingRear = 62, floor = 45, diffuser = 18, sidepod = 70,
                brakeDmg = 27, tyreDmg = 33, tyreBlister = 12,
                drsFault = true, ersFault = true,
                gearboxDmg = 48, engineDmg = 19,
                mguhWear = 55, esWear = 28, ceWear = 36, iceWear = 41, mgukWear = 64, tcWear = 29,
                engineBlown = true, engineSeized = false,
            )
            val cars = List(lay.cars) { if (it == 0) car else PacketBuilder.CarIn() }
            val dmgPkt = pb.damage(1f, 0, cars)
            val sesPkt = pb.session(1f, 0, trackId = 2, length = 5451, laps = 7, type = 15, sc = 0)
            store.ingest(sesPkt, sesPkt.size)
            store.ingest(dmgPkt, dmgPkt.size)
            val f = store.snapshot()
            val p = f.p
            assertEquals(format == 2026, f.is2026)
            assertEquals(14, p.wingFL)
            assertEquals(31, p.wingFR)
            assertEquals(62, p.wingRear)
            assertEquals(45, p.floor)
            assertEquals(18, p.diffuser)
            assertEquals(70, p.sidepod)
            assertTrue(p.brakesDamage.all { it == 27 })
            assertTrue(p.tyreDamage.all { it == 33 })
            assertTrue(p.tyreBlisters.all { it == 12 })
            assertTrue(p.drsFault)
            assertTrue(p.ersFault)
            assertEquals(48, p.gearboxDamage)
            assertEquals(19, p.engineDamage)
            assertEquals(55, p.mguhWear)
            assertEquals(28, p.esWear)
            assertEquals(36, p.ceWear)
            assertEquals(41, p.iceWear)
            assertEquals(64, p.mgukWear)
            assertEquals(29, p.tcWear)
            assertTrue(p.engineBlown)
            assertTrue(!p.engineSeized)
        }
    }

    @Test
    fun sessionDetectionCoversAllFormatsAndShanghaiSprint() {
        val pb = PacketBuilder(Layout.L2026)
        val cars = List(Layout.L2026.cars) { PacketBuilder.CarIn(lapNum = 1, position = it + 1) }

        fun inspectSession(type: Int, laps: Int, trackId: Int = 2, length: Int = 5451): Pair<Frame, List<Radio>> {
            val store = TelemetryStore()
            val eng = RaceEngineer({ 1000L })
            val analyst = Analyst()
            val ses = pb.session(1f, 0, trackId = trackId, length = length, laps = laps, type = type, sc = 0, timeLeft = 1800)
            val lap = pb.lap(1f, 0, cars)
            store.ingest(ses, ses.size)
            store.ingest(lap, lap.size)
            val f = store.snapshot()
            val radios = eng.update(f, analyst.update(f))
            return f to radios
        }

        // Standard granular session types
        val expected = mapOf(
            1 to "FP1", 2 to "FP2", 3 to "FP3",
            5 to "Q1", 6 to "Q2", 7 to "Q3",
            10 to "SQ1", 11 to "SQ2", 12 to "SQ3",
            16 to "Sprint", 18 to "Time Trial",
        )
        for ((code, label) in expected) {
            val (f, radios) = inspectSession(code, laps = if (code == 16) 7 else 0)
            assertEquals(label, f.sessionLabel, "session $code")
            assertTrue(radios.any { it.topic == "greet" }, "missing greet for $label")
        }

        // 7-lap Shanghai Sprint emitted with sessionType=15 ("Race") in 2026 format
        val (sprintFrame, sprintRadios) = inspectSession(type = 15, laps = 7, trackId = 2, length = 5451)
        assertTrue(sprintFrame.isSprint, "expected Shanghai 7-lap race to be detected as Sprint")
        assertEquals("Sprint", sprintFrame.sessionLabel)
        assertTrue(sprintRadios.any { it.topic == "greet" && it.text.contains("Sprint", ignoreCase = true) }, "greet: $sprintRadios")

        // 28-lap Shanghai Grand Prix with sessionType=15 -> stays Race
        val (gpFrame, gpRadios) = inspectSession(type = 15, laps = 28, trackId = 2, length = 5451)
        assertTrue(!gpFrame.isSprint, "28-lap GP should not be flagged as Sprint")
        assertEquals("Race", gpFrame.sessionLabel)
        assertTrue(gpRadios.any { it.topic == "greet" }, "missing GP greet")
    }

    @Test
    fun preloadedTrackMapsCoverAllCircuitsIncludingSpaAndMadrid() {
        assertTrue(TrackMaps.ALL.size >= 32, "expected >=32 track maps, got ${TrackMaps.ALL.size}")
        val spa = TrackMaps.forTrack(10)
        assertNotNull(spa)
        assertTrue(spa.worldAligned)
        assertTrue(spa.xs.size >= 30)
        val madrid = TrackMaps.forTrack(42)
        assertNotNull(madrid)
        assertEquals("Madrid", Names.track(42))
        val p = madrid.projectAtFraction(0.5f)
        assertTrue(p.first.isFinite() && p.second.isFinite())
    }

    @Test
    fun fullDriverNamesAndMyTeamLiveryColorsRoundTrip() {
        assertEquals("Lewis Hamilton", Names.fullDriverName("HAM"))
        assertEquals("Max Verstappen", Names.fullDriverName("Verstappen"))
        assertEquals("Charles Leclerc", Names.fullDriverName("LEC"))
        assertEquals("Arvid Lindblad", Names.fullDriverName("Lindblad"))
        assertEquals("Alex Mercer", Names.fullDriverName("Alex Mercer"))

        for (format in listOf(2025, 2026)) {
            val lay = Layout.forFormat(format)!!
            val pb = PacketBuilder(lay)
            val store = TelemetryStore()
            val greenRgb = 0xFF00D26A.toInt()
            val cars = List(lay.cars) { idx ->
                PacketBuilder.CarIn(
                    position = idx + 1,
                    name = if (idx < 2) "Alex Mercer" else "HAM",
                    team = if (idx < 2) 104 else 1,
                    myTeam = idx < 2,
                    liveryColorRgb = if (idx < 2) greenRgb else 0,
                )
            }
            val part = pb.participants(1f, 0, cars)
            val lap = pb.lap(1f, 0, cars)
            store.ingest(part, part.size)
            store.ingest(lap, lap.size)
            val f = store.snapshot()
            val playerRow = f.rows.first { it.isPlayer }
            assertTrue(playerRow.myTeam, "format $format myTeam")
            assertEquals(greenRgb, playerRow.liveryColorRgb, "format $format liveryColorRgb")
            val rivalRow = f.rows.first { it.idx == 2 }
            assertTrue(!rivalRow.myTeam)
            assertEquals("Lewis Hamilton", Names.fullDriverName(rivalRow.fullName))
        }
    }

    @Test
    fun groundingGuardRejectsRepetitionLoopsTlasAndNonAscii() {
        val adv = Advisor(Phrasebook())
        val facts = "Lewis Hamilton is 1.8 seconds ahead, fronts at 41 percent."
        assertTrue(adv.grounded("Lewis Hamilton is 1.8 seconds ahead, stay smooth.", facts))
        assertTrue(!adv.grounded("Copy sidesidesidesidesides well worth calling!", facts))
        assertTrue(!adv.grounded("HAM is 1.8 seconds ahead.", facts))
        assertTrue(!adv.grounded("Push through midを活用 care.", facts))
        assertTrue(!adv.grounded("Hold00s off your best.", facts))
    }
}
