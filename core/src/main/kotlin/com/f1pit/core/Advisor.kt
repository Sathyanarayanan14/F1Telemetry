package com.f1pit.core

import kotlin.math.abs

/** Turns analysis results into radio wording. Shared by the live engineer and the question answerer. */
object Coach {
    fun cornerMessage(pb: Phrasebook, s: CornerStat): String {
        val turn = s.corner.name
        val loss = "%.2f".format(s.lossS)
        return when (s.cause) {
            Cause.BRAKED_EARLY -> pb.say("corner.early", "turn" to turn, "m" to abs(s.dBrakeM), "loss" to loss)
            Cause.BRAKED_LATE -> pb.say("corner.late", "turn" to turn, "m" to abs(s.dBrakeM), "kph" to abs(s.dMinKph), "loss" to loss)
            Cause.SLOW_APEX -> pb.say("corner.slow", "turn" to turn, "kph" to abs(s.dMinKph), "loss" to loss)
            Cause.LATE_THROTTLE -> pb.say("corner.throttle", "turn" to turn, "m" to abs(s.dThrottleM), "loss" to loss)
            Cause.CLEAN -> pb.say("corner.best", "turn" to turn)
        }
    }

    fun cue(pb: Phrasebook, s: CornerStat): String? {
        val turn = s.corner.name
        return when (s.cause) {
            Cause.BRAKED_EARLY -> pb.say("cue.early", "turn" to turn)
            Cause.BRAKED_LATE -> pb.say("cue.late", "turn" to turn)
            Cause.SLOW_APEX -> pb.say("cue.slow", "turn" to turn)
            Cause.LATE_THROTTLE -> pb.say("cue.throttle", "turn" to turn)
            Cause.CLEAN -> null
        }
    }

    fun focusMessage(pb: Phrasebook, s: Skill, report: LapReport?): String = when (s.key) {
        "overlap" -> pb.say("focus.overlap", "n" to (report?.overlapPct ?: 0))
        "steering" -> pb.say("focus.steering")
        "braking" -> pb.say("focus.braking")
        "traction" -> pb.say("focus.traction")
        "consistency" -> pb.say("focus.consistency")
        else -> pb.say("focus.repeat", "n" to (100 - s.score) * 10 / 35)
    }
}

data class Answer(val intent: Intent, val text: String, val confidence: Float, val driver: Row? = null)

/**
 * Answers the driver's questions from live data, offline. Questions are classified by a small
 * trained model; answers are assembled from real numbers and the phrasebook. When an on-device
 * language model is loaded it is given the same facts plus this draft, and its reply is checked
 * against the facts before it is used.
 */
class Advisor(val pb: Phrasebook, val model: IntentModel = IntentModel.pretrained()) {

    /** A driver mentioned by name ("gap to Norris" or "gap to Lando Norris") overrides the intent. */
    fun findDriver(q: String, f: Frame): Row? {
        val toks = q.lowercase().replace(Regex("[^a-z ]"), " ").split(' ').filter { it.length >= 3 }
        for (r in f.rows) {
            if (r.isPlayer) continue
            val surname = Names.driverSurname(r.fullName).lowercase()
            val full = Names.fullDriverName(r.fullName.ifBlank { r.name }).lowercase()
            val tla = r.name.lowercase()
            val rawFull = r.fullName.lowercase()
            if (toks.any { it == surname || (surname.length >= 4 && surname.contains(it)) || it == tla || full.contains(it) || rawFull.contains(it) }) return r
        }
        return null
    }

    val strat = Strategist(pb)

    fun answer(q: String, f: Frame, ins: Insights): Answer {
        Knowledge.lookup(q)?.let { return Answer(Intent.KNOWLEDGE, it, 1f) }
        val driver = findDriver(q, f)
        if (driver != null) return Answer(Intent.GAP_AHEAD, rival(driver, f), 1f, driver)
        val (intent, prob) = model.classify(q)
        return Answer(intent, compose(intent, f, ins), prob)
    }

    fun compose(intent: Intent, f: Frame, ins: Insights): String {
        val p = f.p
        fun pct(x: Float) = x.toInt()
        return when (intent) {
            Intent.TYRES -> {
                val tail = when {
                    p.maxWear >= 70 -> "They're finished, box."
                    p.maxWear >= 55 -> "Getting close, plan the stop."
                    p.maxWear >= 35 -> "Look after the fronts."
                    else -> "All good."
                } + if (ins.degSPerLap > 0.02f && ins.degConfidence > 0.35f) " Losing ${"%.2f".format(ins.degSPerLap)} a lap." else ""
                pb.say("ans.tyres", "fl" to pct(p.tyreWear[FL]), "fr" to pct(p.tyreWear[FR]), "rl" to pct(p.tyreWear[RL]), "rr" to pct(p.tyreWear[RR]),
                    "comp" to Names.compoundName(p.tyreCompound).lowercase(), "age" to p.tyreAgeLaps, "tail" to tail)
            }
            Intent.TYRE_LIFE -> when {
                p.maxWear >= 70f -> "They're already past seventy percent, worst tyre is ${pct(p.maxWear)}. Box."
                ins.lapsToWear70 >= 0 && ins.wearPerLap > 0f -> pb.say("ans.tyre.life", "laps" to ins.lapsToWear70, "rate" to "%.1f".format(ins.wearPerLap),
                    "tail" to if (f.isRace && f.lapsLeft > ins.lapsToWear70 + 1) "That's short of the ${f.lapsLeft} laps left, so you will need a stop." else "That should get you there.")
                else -> pb.say("ans.tyre.nodata", "wear" to pct(p.maxWear))
            }
            Intent.FUEL -> {
                val margin = if (f.isRace && f.totalLaps > 0) p.fuelRemainingLaps - f.lapsLeft else null
                val tail = when {
                    margin == null -> "No target in this session."
                    margin < -0.5f -> "Short by ${"%.1f".format(-margin)}, lean the mix."
                    margin > 2.5f -> "Plus ${"%.1f".format(margin)}, you can run rich."
                    else -> "On target."
                }
                pb.say("ans.fuel", "laps" to "%.1f".format(p.fuelRemainingLaps), "need" to (if (f.lapsLeft > 0) f.lapsLeft.toString() else "no set number"),
                    "tank" to "%.1f".format(p.fuelInTank), "tail" to tail)
            }
            Intent.GAP_AHEAD -> if (p.gapAheadMs <= 0 || p.aheadName.isEmpty()) pb.say("ans.gap.none") else
                pb.say("ans.gap.ahead", "name" to Names.fullDriverName(p.aheadName), "gap" to Fmt.gap(p.gapAheadMs).drop(1) + " seconds", "tail" to when {
                    ins.aheadTrendS < -0.15f -> "You're closing by ${"%.1f".format(-ins.aheadTrendS)} a lap."
                    ins.aheadTrendS > 0.15f -> "He's pulling away, ${"%.1f".format(ins.aheadTrendS)} a lap."
                    p.gapAheadMs < 1000 -> "That's DRS range."
                    else -> "Holding steady."
                })
            Intent.GAP_BEHIND -> if (p.gapBehindMs <= 0 || p.behindName.isEmpty()) pb.say("ans.gap.none") else
                pb.say("ans.gap.behind", "name" to Names.fullDriverName(p.behindName), "gap" to Fmt.gap(p.gapBehindMs).drop(1) + " seconds", "tail" to when {
                    ins.behindTrendS < -0.15f -> "He's closing, ${"%.1f".format(-ins.behindTrendS)} a lap."
                    ins.behindTrendS > 0.15f -> "You're pulling away."
                    p.gapBehindMs < 1000 -> "He's in DRS range, defend."
                    else -> "Holding steady."
                })
            Intent.POSITION -> {
                val d = p.gridPosition - p.position
                pb.say("ans.position", "pos" to p.position, "lap" to p.lapNum, "laps" to (if (f.totalLaps > 0) f.totalLaps.toString() else "the session"),
                    "tail" to when { d > 0 && f.isRace -> "Up $d from the grid."; d < 0 && f.isRace -> "Down ${-d} from the grid."; else -> "" })
            }
            Intent.LAP_TIME -> {
                val d = if (p.lastLapMs > 0 && p.bestLapMs > 0) p.lastLapMs - p.bestLapMs else 0L
                pb.say("ans.lap", "last" to Fmt.lap(p.lastLapMs), "best" to Fmt.lap(p.bestLapMs),
                    "tail" to if (d > 0) "${"%.3f".format(d / 1000.0)} off your best." else if (d == 0L && p.lastLapMs > 0) "That is your best." else "")
            }
            Intent.SECTORS -> {
                val b = f.bests
                if (b.optimal > 0) pb.say("ans.sectors", "s1" to Fmt.sector(b.myS1), "s2" to Fmt.sector(b.myS2), "s3" to Fmt.sector(b.myS3), "opt" to Fmt.lap(b.optimal),
                    "tail" to (if (b.myLap > b.optimal) "That's ${"%.3f".format((b.myLap - b.optimal) / 1000.0)} better than your best lap." else "That is your best lap already."))
                else "I don't have a full set of valid sectors yet."
            }
            Intent.DELTA -> {
                val d = ins.deltaMs
                if (d == null) pb.say("ans.delta.none") else pb.say("ans.delta", "delta" to Fmt.delta(d), "pred" to Fmt.lap(ins.predictedMs))
            }
            Intent.PIT_NOW -> {
                if (!f.isRace) {
                    val comp = Names.compoundName(p.tyreCompound)
                    val wear = pct(p.maxWear)
                    val deg = if (ins.degSPerLap > 0) "Degradation is ${"%.2f".format(ins.degSPerLap)} seconds per lap." else ""
                    return "${f.sessionLabel} run: ${p.tyreAgeLaps} laps on $comp, wear $wear percent. $deg Box whenever you're ready for changes!"
                }
                if (f.isSprint) {
                    val wear = pct(p.maxWear)
                    val wing = maxOf(p.wingFL, p.wingFR)
                    return when {
                        wear >= 75 || wing >= 35 -> "It's a Sprint, but with wear at $wear percent and wing damage $wing percent — box if it's undriveable!"
                        else -> "Stay out! It's a Sprint race — no mandatory stops, ${f.lapsLeft} laps left and tyres are at $wear percent!"
                    }
                }
                val gain = ins.pitGainS
                val pos = ins.rejoin?.position?.toString() ?: "?"
                when {
                    p.maxWear >= 70f -> pb.say("ans.pit.yes", "wear" to pct(p.maxWear), "gain" to (gain?.let { "%.0f".format(it) } ?: "several"), "pos" to pos)
                    gain != null && gain > 2f -> pb.say("ans.pit.yes", "wear" to pct(p.maxWear), "gain" to "%.0f".format(gain), "pos" to pos)
                    gain != null -> pb.say("ans.pit.no", "wear" to pct(p.maxWear), "gain" to "%.0f".format(gain))
                    p.maxWear < 45f -> "No need yet, worst tyre is ${pct(p.maxWear)} percent."
                    else -> pb.say("ans.pit.maybe", "wear" to pct(p.maxWear))
                }
            }
            Intent.PIT_REJOIN -> {
                val r = ins.rejoin
                if (r == null) pb.say("ans.rejoin.none") else pb.say("ans.rejoin", "pos" to r.position, "name" to Names.fullDriverName(r.aheadName).ifEmpty { "nobody" },
                    "gap" to "%.1f".format(r.aheadGapS), "loss" to "%.0f".format(ins.pitLossS))
            }
            Intent.WEATHER -> if (f.weather >= 3 || f.forecast.any { it.rainPct >= 50 && it.offsetMin > 0 }) strat.rainDecision(f) + " Track ${f.trackTemp} degrees, air ${f.airTemp}." else {
                val rain = f.forecast.firstOrNull { it.rainPct >= 40 && it.offsetMin > 0 }
                val tail = if (rain != null) "Rain ${rain.rainPct} percent in ${rain.offsetMin} minutes." else "No rain in the forecast."
                pb.say("ans.weather", "now" to Names.weather(f.weather), "track" to f.trackTemp, "air" to f.airTemp, "tail" to tail)
            }
            Intent.DAMAGE -> {
                val body = p.wingFL + p.wingFR + p.wingRear + p.floor + p.diffuser + p.sidepod
                val pu = maxOf(p.engineDamage, p.gearboxDamage)
                val clean = body + pu == 0 && !p.drsFault && !p.ersFault
                val extra = buildString {
                    if (p.diffuser > 5) append("Diffuser ${p.diffuser}%, ")
                    if (p.sidepod > 5) append("sidepod ${p.sidepod}%, ")
                    if (p.gearboxDamage > 10) append("gearbox ${p.gearboxDamage}%, ")
                    if (p.drsFault) append(if (f.is2026) "active aero fault, " else "DRS fault, ")
                }
                pb.say("ans.damage", "fl" to p.wingFL, "fr" to p.wingFR, "rw" to p.wingRear, "floor" to p.floor, "eng" to p.engineDamage,
                    "tail" to if (clean) "Car is completely clean — zero damage!" else extra + if (maxOf(p.wingFL, p.wingFR, p.wingRear) >= 20) "That wing damage is costing serious downforce." else "Minor knock, keep pushing!")
            }
            Intent.ENERGY -> {
                val pctE = (p.ersStoreJ / 4_000_000f * 100).toInt()
                val tail = if (f.format == 2026) {
                    if (p.overtakeAvailable) "Overtake mode is available." else "Overtake mode is not available."
                } else if (p.drsAllowed) "DRS is available." else "DRS is not available."
                pb.say("ans.energy", "pct" to pctE, "mode" to Names.ersMode(p.ersDeployMode).lowercase(), "tail" to tail)
            }
            Intent.IMPROVE -> {
                val parts = ArrayList<String>()
                ins.lastReport?.corners?.firstOrNull { it.cause != Cause.CLEAN }?.let { parts += Coach.cornerMessage(pb, it) }
                ins.focus?.let { parts += Coach.focusMessage(pb, it, ins.lastReport) }
                if (parts.isEmpty()) pb.say("ans.improve.none") else pb.say("ans.improve", "tail" to parts.joinToString(" "))
            }
            Intent.CORNERS -> {
                val s = ins.lastReport?.corners
                val worst = s?.firstOrNull { it.cause != Cause.CLEAN }
                if (worst == null) pb.say("ans.improve.none") else pb.say("ans.corners", "tail" to Coach.cornerMessage(pb, worst))
            }
            Intent.BRAKES -> {
                val t = p.brakeTemp.maxOrNull() ?: 0
                val locks = ins.lastReport?.lockups ?: 0
                val tail = when {
                    t > 950 -> "Too hot, lift earlier."
                    t in 1..250 -> "Cold, get some heat in."
                    locks > 0 -> "$locks lock-ups last lap, bias is ${p.brakeBias} percent front."
                    else -> "In the window, bias ${p.brakeBias} percent front."
                }
                pb.say("ans.brakes", "temp" to t, "tail" to tail)
            }
            Intent.PENALTY -> pb.say("ans.penalty", "sec" to p.penaltiesSec, "warn" to p.warnings, "tail" to when {
                p.unservedDriveThrough > 0 -> "You have a drive-through to serve."
                p.unservedStopGo > 0 -> "You have a stop-go to serve."
                p.warnings >= 3 -> "One more warning will cost a penalty."
                else -> "Nothing to serve."
            })
            Intent.LAPS_LEFT -> if (f.totalLaps > 0 && f.isRace) pb.say("ans.laps.left", "n" to f.lapsLeft, "tail" to "Fuel covers ${"%.1f".format(p.fuelRemainingLaps)}.")
                else "${f.sessionTimeLeft / 60} minutes ${f.sessionTimeLeft % 60} seconds left in the session."
            Intent.SAFETY_CAR -> pb.say("ans.sc", "state" to when (f.safetyCar) { 1 -> "Safety car is out"; 2 -> "Virtual safety car"; 3 -> "Formation lap"; else -> "Track is green" },
                "tail" to when (p.fiaFlag) { 3 -> "Yellow flag in your sector."; 2 -> "Blue flag, let him by."; else -> "" })
            Intent.PUSH_OR_SAVE -> strat.pushOrSave(f, ins)
            Intent.UNDERCUT -> strat.undercut(f, ins)
            Intent.STAY_OUT -> strat.stayOut(f, ins)
            Intent.DEFEND -> strat.defend(f, ins)
            Intent.ATTACK -> strat.attack(f, ins)
            Intent.TYRE_MANAGE -> strat.tyreManage(f, ins)
            Intent.FUEL_SAVE -> strat.fuelSave(f, ins)
            Intent.ERS_PLAN -> strat.ersPlan(f, ins)
            Intent.COMPOUND -> strat.compound(f, ins)
            Intent.RACE_PACE -> strat.racePace(f, ins)
            Intent.STINT_PLAN -> strat.stintPlan(f, ins)
            Intent.FASTEST_LAP -> strat.fastestLap(f)
            Intent.CONSISTENCY -> strat.consistency(f, ins)
            Intent.TRACK_TIPS -> Knowledge.trackTip(Names.track(f.trackId)) ?: "I don't have notes for this track yet."
            Intent.KNOWLEDGE -> "Ask me what a term means, for example DRS, undercut or trail braking."
            Intent.RADIO_CHECK -> pb.say("ans.radio")
            Intent.THANKS -> pb.say("ans.thanks")
            Intent.UNKNOWN -> pb.say("ans.unknown")
        }.trim()
    }

    private fun rival(r: Row, f: Frame): String {
        val me = f.me
        val diff = if (me != null) (r.gapLeaderMs - me.gapLeaderMs) / 1000f else 0f
        val where = if (r.position < (me?.position ?: 0)) "ahead of" else "behind"
        val tail = buildString {
            if (r.lastLapMs > 0) append("Last lap ${Fmt.lap(r.lastLapMs)}. ")
            if (r.compound != 0) append("On ${Names.compoundName(r.compound).lowercase()}s, ${r.tyreAge} laps. ")
            append(if (r.pitStops == 0) "No stops yet." else "${r.pitStops} stop${if (r.pitStops > 1) "s" else ""}.")
        }
        val sname = Names.fullDriverName(r.fullName.ifBlank { r.name })
        return pb.say("ans.rival", "name" to sname, "pos" to r.position, "gap" to "%.1f s".format(abs(diff)), "where" to where, "tail" to tail)
    }

    // ---------- language-model support ----------

    fun factSheet(f: Frame, ins: Insights): String {
        val p = f.p
        val sb = StringBuilder()
        val regTag = if (f.is2026) "2026 regulations (no MGU-H, active aero, overtake mode)" else "2025 regulations (MGU-H, DRS)"
        val sessNote = when {
            f.isSprint -> "${f.sessionLabel} (Sprint race, NO mandatory pit stop)"
            f.isRace -> "${f.sessionLabel} (Grand Prix)"
            else -> f.sessionLabel
        }
        sb.append("Session: $sessNote at ${Names.track(f.trackId)}, $regTag, ${Names.weather(f.weather)}, track ${f.trackTemp}C, air ${f.airTemp}C.\n")
        sb.append("Lap ${p.lapNum} of ${f.totalLaps}, position P${p.position} (started P${p.gridPosition}).\n")
        sb.append("Last lap ${Fmt.lap(p.lastLapMs)}, best ${Fmt.lap(p.bestLapMs)}, optimal ${Fmt.lap(f.bests.optimal)}.\n")
        ins.deltaMs?.let { sb.append("Live delta to best lap ${Fmt.delta(it)}, predicted ${Fmt.lap(ins.predictedMs)}.\n") }
        val sAhead = Names.fullDriverName(p.aheadName)
        val sBehind = Names.fullDriverName(p.behindName)
        if (p.gapAheadMs > 0) sb.append("Ahead: $sAhead ${Fmt.gap(p.gapAheadMs)} (trend ${"%.1f".format(ins.aheadTrendS)} s per lap).\n")
        if (p.gapBehindMs > 0) sb.append("Behind: $sBehind ${Fmt.gap(p.gapBehindMs)} (trend ${"%.1f".format(ins.behindTrendS)} s per lap).\n")
        sb.append("Tyres ${Names.compoundName(p.tyreCompound)}, ${p.tyreAgeLaps} laps old, wear FL ${p.tyreWear[FL].toInt()} FR ${p.tyreWear[FR].toInt()} RL ${p.tyreWear[RL].toInt()} RR ${p.tyreWear[RR].toInt()} percent")
        if (ins.wearPerLap > 0) sb.append(", ${"%.1f".format(ins.wearPerLap)} percent per lap, about ${ins.lapsToWear70} laps to 70 percent")
        if (ins.degSPerLap > 0) sb.append(", degradation ${"%.2f".format(ins.degSPerLap)} s per lap")
        sb.append(".\nSurface temps ${p.tyreSurface.joinToString("/")}, brake temps max ${p.brakeTemp.maxOrNull() ?: 0}.\n")
        sb.append("Fuel ${"%.1f".format(p.fuelRemainingLaps)} laps, ${f.lapsLeft} laps to go. Mix ${Names.fuelMix(p.fuelMix)}. Brake bias ${p.brakeBias}.\n")
        sb.append("Battery ${(p.ersStoreJ / 40000f).toInt()} percent, mode ${Names.ersMode(p.ersDeployMode)}.\n")
        sb.append("Penalties ${p.penaltiesSec}s, track-limit warnings ${p.warnings}.\n")
        sb.append("Body damage: front wing ${p.wingFL}/${p.wingFR}, rear wing ${p.wingRear}, floor ${p.floor}, diffuser ${p.diffuser}, sidepod ${p.sidepod}, brakes max ${p.brakesDamage.maxOrNull() ?: 0}.\n")
        sb.append("PU wear: ICE ${p.iceWear}, TC ${p.tcWear}, MGU-K ${p.mgukWear}, ${if (!f.is2026) "MGU-H ${p.mguhWear}, " else ""}ES ${p.esWear}, CE ${p.ceWear}, gearbox ${p.gearboxDamage}, engine damage ${p.engineDamage}.\n")
        ins.pitGainS?.let { sb.append("Stopping now gains ${"%.0f".format(it)} seconds.\n") }
        ins.rejoin?.let { sb.append("If boxing now: rejoin P${it.position}, ${Names.fullDriverName(it.aheadName)} ${"%.1f".format(it.aheadGapS)} ahead, pit loss ${"%.0f".format(ins.pitLossS)}s.\n") }
        ins.lastReport?.let { r ->
            sb.append("Last lap sectors ${Fmt.sector(r.s1)} ${Fmt.sector(r.s2)} ${Fmt.sector(r.s3)}, pedal overlap ${r.overlapPct} percent, lock-ups ${r.lockups}, wheelspin ${r.spins}.\n")
            r.corners.filter { it.cause != Cause.CLEAN }.take(2).forEach {
                sb.append("${it.corner.name}: lost ${"%.2f".format(it.lossS)}s, cause ${it.cause.name.lowercase().replace('_', ' ')}.\n")
            }
        }
        val near = f.rows.filter { !it.isPlayer && abs(it.position - p.position) <= 2 }.sortedBy { it.position }
        for (r in near) {
            val dName = Names.fullDriverName(r.fullName.ifBlank { r.name })
            sb.append("P${r.position} $dName: ${Names.compoundName(r.compound)} ${r.tyreAge} laps, ${r.pitStops} stops, last lap ${Fmt.lap(r.lastLapMs)}.\n")
        }
        sb.append("Pit loss ${"%.0f".format(ins.pitLossS)} s, stops done ${p.numPitStops}.\n")
        sb.append(strat.facts(f, ins))
        ins.focus?.let { sb.append("Weakest driving skill: ${it.label} (${it.score}/100).\n") }
        f.forecast.firstOrNull { it.rainPct >= 40 }?.let { sb.append("Forecast: ${it.rainPct} percent rain in ${it.offsetMin} minutes.\n") }
        return sb.toString()
    }

    fun llmPrompt(q: String, f: Frame, ins: Insights, draft: String): String =
        "LIVE FACTS:\n${factSheet(f, ins)}\nPIT WALL ANALYSIS (ground truth): $draft\n\n" +
            "DRIVER ASKS: $q\n" +
            "Give a direct, clear F1 race engineer reply in 1 to 2 short sentences (max 30 words). " +
            "Always use FULL driver names from LIVE FACTS (e.g. Lewis Hamilton, Charles Leclerc) — NEVER 3-letter codes or partial abbreviations. " +
            "Only quote numbers present above. Output clean English words only."

    /** True when every number in [reply] appears in [source] and text has no loops, TLAs, or token corruption. */
    fun grounded(reply: String, source: String): Boolean {
        if (reply.isBlank() || reply.length > 320) return false
        for (ch in reply) {
            val code = ch.code
            val isAscii = code in 32..126
            val isAllowedSymbol = ch == '°' || ch == '’' || ch == '‘' || ch == '“' || ch == '”' || ch == '—' || ch == '–'
            if (!isAscii && !isAllowedSymbol) return false
        }
        // Reject token repetition loops (e.g. "sidesidesides") and repeated-letter glitches
        if (reply.contains(Regex("([a-zA-Z]{2,})\\1{2,}", RegexOption.IGNORE_CASE))) return false
        if (reply.contains(Regex("([a-zA-Z])\\1{3,}", RegexOption.IGNORE_CASE))) return false
        // Reject raw 3-letter uppercase F1 driver shortforms
        if (reply.contains(RAW_TLA_RX)) return false
        // Reject corrupted token glitches like "Hold00s", "Holdides", "00.10s", or known subword glues
        if (reply.contains(Regex("[A-Za-z]+[0-9]{2,}[a-z]*"))) return false
        if (reply.contains(Regex("\\b(kerhop|brakeels|holdides)\\b", RegexOption.IGNORE_CASE))) return false

        val rx = Regex("\\d+(?:[.:]\\d+)*")
        val allowed = rx.findAll(source).map { it.value }.toSet()
        val allowedNum = allowed.mapNotNull { it.toDoubleOrNull() }
        for (m in rx.findAll(reply)) {
            val s = m.value
            if (s in allowed) continue
            val d = s.toDoubleOrNull()
            if (d != null && d <= 3.0 && d == Math.floor(d)) continue
            if (d != null && allowedNum.any { abs(it - d) <= 0.06 }) continue
            return false
        }
        return true
    }

    companion object {
        private val RAW_TLA_RX = Regex("\\b(VER|HAM|LEC|NOR|PIA|RUS|SAI|ALO|STR|GAS|OCO|ALB|TSU|RIC|LAW|COL|BEA|ANT|BOT|ZHO|HUL|MAG|DOO|BOR|HAD|PER|SAR|DEV|LIN)\\b")

        fun systemPrompt(persona: Persona): String {
            val voice = when (persona) {
                Persona.CALM -> "calm, confident and reassuring like a veteran F1 race engineer"
                Persona.DIRECT -> "crisp, clear, decisive and natural like a pit-wall race engineer"
                Persona.HYPE -> "energetic, focused and encouraging without ever rambling"
            }
            return "You are an F1 race engineer speaking live to your driver on team radio. " +
                "Tone: $voice. Keep replies to 1 or 2 short, crisp English sentences (under 30 words). " +
                "STRICT RULES:\n" +
                "1. ALWAYS say drivers' FULL names as written in LIVE FACTS (e.g. 'Lewis Hamilton', 'Max Verstappen', 'Charles Leclerc'). NEVER use 3-letter codes (HAM, VER, LEC) and NEVER invent shortened names (never 'Leur', 'Verst', 'Leib').\n" +
                "2. ONLY use numbers and facts present in LIVE FACTS or PIT WALL ANALYSIS. Never guess or invent data.\n" +
                "3. Output clean standard English words only — no non-Latin characters, no repetition loops, no markdown, no <think> tags.\n" +
                "Example 1 - Driver: gap to Lewis Hamilton? Engineer: Lewis Hamilton is 1.8 seconds ahead and you are taking two tenths a lap out of him. Keep pushing, we have the pace.\n" +
                "Example 2 - Driver: how are my tyres? Engineer: Fronts are at 41 percent, rears 33 — good for about six more laps, just mind the front-left."
        }
    }
}
