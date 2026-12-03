package com.f1pit.core

/** Wheel arrays in the UDP spec are ordered: rear-left, rear-right, front-left, front-right. */
const val RL = 0
const val RR = 1
const val FL = 2
const val FR = 3

data class GameEvent(
    val seq: Long,
    val code: String,
    val vehicleIdx: Int,
    val other: Int,
    val text: String,
    val penaltyType: Int = -1,
    val infringementType: Int = -1,
    val timeSec: Int = 255,
)

/** One finished lap from the game's own session history (so sector times and validity are exact). */
data class LapRec(
    val lap: Int, val ms: Long, val s1: Int, val s2: Int, val s3: Int,
    val valid: Boolean, val s1Valid: Boolean, val s2Valid: Boolean, val s3Valid: Boolean,
)

data class Stint(val endLap: Int, val actual: Int, val visual: Int)

data class Forecast(val offsetMin: Int, val weather: Int, val rainPct: Int, val trackTemp: Int, val airTemp: Int)

/** Best times in ms (0 = none yet). "my" = this driver, "all" = anyone in the session. */
data class Bests(
    val myLap: Long = 0, val myS1: Int = 0, val myS2: Int = 0, val myS3: Int = 0,
    val allLap: Long = 0, val allS1: Int = 0, val allS2: Int = 0, val allS3: Int = 0,
) {
    val optimal: Long get() = if (myS1 > 0 && myS2 > 0 && myS3 > 0) (myS1 + myS2 + myS3).toLong() else 0L
}

enum class Tone { PURPLE, GREEN, YELLOW, NONE }

/** Timing-screen colours: purple = session best, green = personal best, yellow = slower. */
fun toneOf(v: Int, my: Int, all: Int): Tone = when {
    v <= 0 -> Tone.NONE
    all > 0 && v <= all -> Tone.PURPLE
    my > 0 && v <= my -> Tone.GREEN
    else -> Tone.YELLOW
}

/** One row of the timing tower / track map. */
data class Row(
    val idx: Int,
    val position: Int,
    val name: String,
    val team: Int,
    val lap: Int,
    val gapAheadMs: Int,
    val gapLeaderMs: Int,
    val pitStatus: Int,
    val x: Float,
    val z: Float,
    val lapDistance: Float,
    val lastLapMs: Long,
    val bestLapMs: Long,
    val resultStatus: Int,
    val isPlayer: Boolean,
    val compound: Int = 0,
    val tyreAge: Int = 0,
    val pitStops: Int = 0,
    val penaltiesSec: Int = 0,
    val speedKph: Int = 0,
    val fullName: String = "",
    val myTeam: Boolean = false,
    val liveryColorRgb: Int = 0,
)

/** Everything the dashboard needs about the player's own car. */
data class Player(
    // driving inputs
    val speedKph: Int = 0,
    val throttle: Float = 0f,
    val brake: Float = 0f,
    val steer: Float = 0f,            // -1 (left) .. +1 (right)
    val gear: Int = 0,
    val rpm: Int = 0,
    val maxRpm: Int = 13000,
    val revLightsPct: Int = 0,
    val drs: Boolean = false,
    // load and grip
    val gLat: Float = 0f,
    val gLong: Float = 0f,
    val gVert: Float = 0f,
    val slip: List<Float> = List(4) { 0f },         // wheel slip ratio, RL RR FL FR
    val frontWheelAngleDeg: Float = 0f,
    // tyres / brakes (arrays ordered RL, RR, FL, FR)
    val tyreSurface: List<Int> = List(4) { 0 },
    val tyreInner: List<Int> = List(4) { 0 },
    val tyrePressure: List<Float> = List(4) { 0f },
    val brakeTemp: List<Int> = List(4) { 0 },
    val tyreWear: List<Float> = List(4) { 0f },     // percent
    val tyreDamage: List<Int> = List(4) { 0 },
    val tyreCompound: Int = 0,                      // visual compound id
    val tyreAgeLaps: Int = 0,
    // energy
    val fuelInTank: Float = 0f,
    val fuelCapacity: Float = 0f,
    val fuelRemainingLaps: Float = 0f,
    val fuelMix: Int = 0,
    val ersStoreJ: Float = 0f,
    val ersDeployMode: Int = 0,
    val ersHarvestedJ: Float = 0f,
    val ersDeployedJ: Float = 0f,
    val ersHarvestLimitJ: Float = 0f,
    val brakeBias: Int = 0,
    val drsAllowed: Boolean = false,
    val fiaFlag: Int = 0,
    val pitLimiter: Boolean = false,
    val engineTemp: Int = 0,
    // 2026 regulations
    val aeroStraightMode: Boolean = false,
    val aeroAvailable: Boolean = false,
    val overtakeAvailable: Boolean = false,
    val overtakeActive: Boolean = false,
    val overtakeInMetres: Int = 0,
    // timing
    val position: Int = 0,
    val gridPosition: Int = 0,
    val lapNum: Int = 0,
    val lapDistance: Float = 0f,
    val sector: Int = 0,                            // 0,1,2
    val currentLapMs: Long = 0,
    val lastLapMs: Long = 0,
    val bestLapMs: Long = 0,
    val s1Ms: Int = 0,
    val s2Ms: Int = 0,
    val gapAheadMs: Int = 0,
    val gapBehindMs: Int = 0,
    val gapLeaderMs: Int = 0,
    val aheadName: String = "",
    val behindName: String = "",
    val lapInvalid: Boolean = false,
    val penaltiesSec: Int = 0,
    val warnings: Int = 0,
    val unservedDriveThrough: Int = 0,
    val unservedStopGo: Int = 0,
    val pitStatus: Int = 0,
    val numPitStops: Int = 0,
    // damage & wear (all 46 bytes of CarDamageData)
    val wingFL: Int = 0, val wingFR: Int = 0, val wingRear: Int = 0, val floor: Int = 0,
    val diffuser: Int = 0, val sidepod: Int = 0,
    val brakesDamage: List<Int> = List(4) { 0 },     // RL, RR, FL, FR (%)
    val tyreBlisters: List<Int> = List(4) { 0 },     // RL, RR, FL, FR (%)
    val drsFault: Boolean = false,
    val ersFault: Boolean = false,
    val gearboxDamage: Int = 0,
    val engineDamage: Int = 0,
    val engineWear: Int = 0,
    val mguhWear: Int = 0,                           // 2025 only (removed in 2026 regs)
    val esWear: Int = 0,
    val ceWear: Int = 0,
    val iceWear: Int = 0,
    val mgukWear: Int = 0,
    val tcWear: Int = 0,
    val engineBlown: Boolean = false,
    val engineSeized: Boolean = false,
) {
    val avgWear get() = tyreWear.average().toFloat()
    val maxWear get() = tyreWear.maxOrNull() ?: 0f
    val frontWear get() = (tyreWear[FL] + tyreWear[FR]) / 2f
    val rearWear get() = (tyreWear[RL] + tyreWear[RR]) / 2f
    val leftWear get() = (tyreWear[FL] + tyreWear[RL]) / 2f
    val rightWear get() = (tyreWear[FR] + tyreWear[RR]) / 2f
    val inPit get() = pitStatus != 0
}

data class Frame(
    val connected: Boolean = false,
    val format: Int = 0,
    val unsupportedFormat: Int = 0,
    val packetsPerSec: Int = 0,
    val sessionType: Int = 0,
    val sprintDetected: Boolean = false,
    val formula: Int = 0,
    val trackId: Int = -1,
    val trackLength: Int = 0,
    val totalLaps: Int = 0,
    val weather: Int = 0,
    val trackTemp: Int = 0,
    val airTemp: Int = 0,
    val safetyCar: Int = 0,
    val pitSpeedLimit: Int = 80,
    val sessionTimeLeft: Int = 0,
    val playerIdx: Int = 0,
    val numCars: Int = 0,
    val p: Player = Player(),
    val rows: List<Row> = emptyList(),
    val events: List<GameEvent> = emptyList(),
    val laps: List<LapRec> = emptyList(),
    val stints: List<Stint> = emptyList(),
    val bests: Bests = Bests(),
    val forecast: List<Forecast> = emptyList(),
    val time: Float = 0f,
) {
    val isSprint get() = sessionType in 16..17 || (sessionType == 15 && sprintDetected)
    val isRace get() = sessionType in 15..17
    val isQuali get() = sessionType in 5..14
    val isSprintQuali get() = sessionType in 10..14
    val isPractice get() = sessionType in 1..4
    val isTimeTrial get() = sessionType == 18
    val is2026 get() = format == 2026
    val sessionLabel get() = Names.session(sessionType, sprintDetected)
    val lapsLeft get() = if (totalLaps > 0) (totalLaps - p.lapNum + 1).coerceAtLeast(0) else 0
    val me: Row? get() = rows.firstOrNull { it.isPlayer }
}

object Names {
    private val tracks = listOf(
        "Melbourne", "Paul Ricard", "Shanghai", "Sakhir", "Catalunya", "Monaco", "Montreal", "Silverstone",
        "Hockenheim", "Hungaroring", "Spa", "Monza", "Singapore", "Suzuka", "Abu Dhabi", "Austin", "Interlagos",
        "Red Bull Ring", "Sochi", "Mexico City", "Baku", "Sakhir Short", "Silverstone Short", "Austin Short",
        "Suzuka Short", "Hanoi", "Zandvoort", "Imola", "Portimao", "Jeddah", "Miami", "Las Vegas", "Lusail",
    )
    fun track(id: Int) = when (id) {
        39 -> "Silverstone Reverse"
        40 -> "Austria Reverse"
        41 -> "Zandvoort Reverse"
        42 -> "Madrid"
        else -> tracks.getOrNull(id) ?: if (id < 0) "-" else "Track #$id"
    }

    fun session(t: Int, isSprint: Boolean = false) = when (t) {
        1 -> "FP1"
        2 -> "FP2"
        3 -> "FP3"
        4 -> "Practice"
        5 -> "Q1"
        6 -> "Q2"
        7 -> "Q3"
        8 -> "Short Quali"
        9 -> "One-Shot Quali"
        10 -> "SQ1"
        11 -> "SQ2"
        12 -> "SQ3"
        13 -> "Sprint Quali"
        14 -> "One-Shot SQ"
        15 -> if (isSprint) "Sprint" else "Race"
        16, 17 -> "Sprint"
        18 -> "Time Trial"
        else -> "Session"
    }

    fun compound(visual: Int) = when (visual) {
        16 -> "S"; 17 -> "M"; 18 -> "H"; 7 -> "I"; 8 -> "W"; else -> "?"
    }

    fun compoundName(visual: Int) = when (visual) {
        16 -> "Soft"; 17 -> "Medium"; 18 -> "Hard"; 7 -> "Inter"; 8 -> "Wet"; else -> "Unknown"
    }

    fun weather(w: Int) = when (w) {
        0 -> "Clear"; 1 -> "Light cloud"; 2 -> "Overcast"; 3 -> "Light rain"; 4 -> "Heavy rain"; 5 -> "Storm"; else -> "-"
    }

    fun ersMode(m: Int) = when (m) { 0 -> "None"; 1 -> "Medium"; 2 -> "Hotlap"; 3 -> "Overtake"; else -> "-" }
    fun fuelMix(m: Int) = when (m) { 0 -> "Lean"; 1 -> "Standard"; 2 -> "Rich"; 3 -> "Max"; else -> "-" }

    private val TLA_TO_FULL = mapOf(
        "HAM" to "Lewis Hamilton",
        "VER" to "Max Verstappen",
        "LEC" to "Charles Leclerc",
        "NOR" to "Lando Norris",
        "PIA" to "Oscar Piastri",
        "RUS" to "George Russell",
        "SAI" to "Carlos Sainz",
        "ALO" to "Fernando Alonso",
        "STR" to "Lance Stroll",
        "GAS" to "Pierre Gasly",
        "OCO" to "Esteban Ocon",
        "ALB" to "Alex Albon",
        "TSU" to "Yuki Tsunoda",
        "RIC" to "Daniel Ricciardo",
        "LAW" to "Liam Lawson",
        "COL" to "Franco Colapinto",
        "BEA" to "Oliver Bearman",
        "ANT" to "Kimi Antonelli",
        "BOT" to "Valtteri Bottas",
        "ZHO" to "Guanyu Zhou",
        "HUL" to "Nico Hulkenberg",
        "MAG" to "Kevin Magnussen",
        "DOO" to "Jack Doohan",
        "BOR" to "Gabriel Bortoleto",
        "HAD" to "Isack Hadjar",
        "PER" to "Sergio Perez",
        "SAR" to "Logan Sargeant",
        "DEV" to "Nyck de Vries",
        "LIN" to "Arvid Lindblad",
    )

    private val SURNAME_TO_FULL = mapOf(
        "HAMILTON" to "Lewis Hamilton",
        "VERSTAPPEN" to "Max Verstappen",
        "LECLERC" to "Charles Leclerc",
        "NORRIS" to "Lando Norris",
        "PIASTRI" to "Oscar Piastri",
        "RUSSELL" to "George Russell",
        "SAINZ" to "Carlos Sainz",
        "ALONSO" to "Fernando Alonso",
        "STROLL" to "Lance Stroll",
        "GASLY" to "Pierre Gasly",
        "OCON" to "Esteban Ocon",
        "ALBON" to "Alex Albon",
        "TSUNODA" to "Yuki Tsunoda",
        "RICCIARDO" to "Daniel Ricciardo",
        "LAWSON" to "Liam Lawson",
        "COLAPINTO" to "Franco Colapinto",
        "BEARMAN" to "Oliver Bearman",
        "ANTONELLI" to "Kimi Antonelli",
        "BOTTAS" to "Valtteri Bottas",
        "ZHOU" to "Guanyu Zhou",
        "HULKENBERG" to "Nico Hulkenberg",
        "HÜLKENBERG" to "Nico Hulkenberg",
        "MAGNUSSEN" to "Kevin Magnussen",
        "DOOHAN" to "Jack Doohan",
        "BORTOLETO" to "Gabriel Bortoleto",
        "HADJAR" to "Isack Hadjar",
        "PEREZ" to "Sergio Perez",
        "PÉREZ" to "Sergio Perez",
        "SARGEANT" to "Logan Sargeant",
        "VRIES" to "Nyck de Vries",
        "DE VRIES" to "Nyck de Vries",
        "LINDBLAD" to "Arvid Lindblad",
    )

    private val DRIVER_SURNAMES = mapOf(
        "HAM" to "Hamilton", "VER" to "Verstappen", "LEC" to "Leclerc", "NOR" to "Norris",
        "PIA" to "Piastri", "RUS" to "Russell", "SAI" to "Sainz", "ALO" to "Alonso",
        "STR" to "Stroll", "GAS" to "Gasly", "OCO" to "Ocon", "ALB" to "Albon",
        "TSU" to "Tsunoda", "RIC" to "Ricciardo", "LAW" to "Lawson", "COL" to "Colapinto",
        "BEA" to "Bearman", "ANT" to "Antonelli", "BOT" to "Bottas", "ZHO" to "Zhou",
        "HUL" to "Hulkenberg", "MAG" to "Magnussen", "DOO" to "Doohan", "BOR" to "Bortoleto",
        "HAD" to "Hadjar", "PER" to "Perez", "SAR" to "Sargeant", "DEV" to "De Vries",
        "LIN" to "Lindblad",
    )

    /** "Lewis Hamilton" -> "HAM". */
    fun tla(name: String): String {
        val last = name.trim().split(' ').lastOrNull().orEmpty()
        return last.take(3).uppercase().ifEmpty { "---" }
    }

    /** Expands abbreviations or surnames to a clean, full spoken driver name (e.g. "HAM" -> "Lewis Hamilton"). */
    fun fullDriverName(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return ""
        val upper = trimmed.uppercase()
        TLA_TO_FULL[upper]?.let { return it }
        SURNAME_TO_FULL[upper]?.let { return it }
        val parts = trimmed.split(' ', '.').filter { it.isNotBlank() }
        val lastUpper = parts.lastOrNull()?.uppercase().orEmpty()
        if (parts.size >= 2) {
            SURNAME_TO_FULL[lastUpper]?.let { return it }
            return parts.joinToString(" ") { w ->
                w.lowercase().replaceFirstChar { c -> c.uppercase() }
            }
        }
        // Single token that is an unknown 3-letter uppercase tag -> avoid reading gibberish codes
        if (trimmed.length <= 3 && trimmed == upper && trimmed.all { it.isLetter() }) {
            return "that driver"
        }
        return trimmed.lowercase().replaceFirstChar { c -> c.uppercase() }
    }

    /** Expands short abbreviation or full name to a clean surname (used for matching/display when compact). */
    fun driverSurname(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return ""
        val upper = trimmed.uppercase()
        DRIVER_SURNAMES[upper]?.let { return it }
        val parts = trimmed.split(' ').filter { it.isNotBlank() }
        val last = parts.lastOrNull().orEmpty()
        DRIVER_SURNAMES[last.take(3).uppercase()]?.let { return it }
        return if (last.length >= 2) last else trimmed
    }
}

object Fmt {
    fun lap(ms: Long): String {
        if (ms <= 0) return "--:--.---"
        val m = ms / 60000
        val s = (ms % 60000) / 1000
        val t = ms % 1000
        return "%d:%02d.%03d".format(m, s, t)
    }

    fun sector(ms: Int): String = if (ms <= 0) "--.---" else "%.3f".format(ms / 1000.0)

    fun gap(ms: Int): String = if (ms <= 0) "--" else "+%.3f".format(ms / 1000.0)

    fun delta(ms: Long): String = (if (ms >= 0) "+" else "-") + "%.3f".format(Math.abs(ms) / 1000.0)

    fun secs(ms: Int): String = "%.1f".format(ms / 1000.0)
}
