package com.f1pit.core

/**
 * Byte layouts of the two UDP formats the game can emit.
 *
 *  - 2025: original F1 25 format, 22 car slots.
 *  - 2026: "2026 Season Pack" format, 24 car slots, quantised g-forces, 16-bit ids,
 *          Car Telemetry 2 packet (active aero / overtake mode).
 *
 * Sizes were checked against the published packet sizes (see LayoutTest).
 */
data class Layout(
    val format: Int,
    val cars: Int,
    val motionCar: Int,
    val telCar: Int,
    val statusCar: Int,
    val partCar: Int,
    val gForceQuantised: Boolean,
    val engineTempWide: Boolean,      // 2025: uint16 engine temp, 2026: uint8
    val hasHarvestLimit: Boolean,     // 2026 adds m_ersHarvestLimitPerLap to Car Status
) {
    val lapCar = 57
    val damageCar = 46
    val tel2Car = 10

    val motionSize get() = HEADER + cars * motionCar
    val lapSize get() = HEADER + cars * lapCar + 2
    val telSize get() = HEADER + cars * telCar + 3
    val statusSize get() = HEADER + cars * statusCar
    val damageSize get() = HEADER + cars * damageCar
    val partSize get() = HEADER + 1 + cars * partCar
    val tel2Size get() = HEADER + cars * tel2Car

    companion object {
        const val HEADER = 29
        const val SESSION_SIZE_2025 = 753
        const val SESSION_SIZE_2026 = 926

        val L2025 = Layout(2025, 22, 60, 60, 55, 57, gForceQuantised = false, engineTempWide = true, hasHarvestLimit = false)
        val L2026 = Layout(2026, 24, 54, 59, 59, 60, gForceQuantised = true, engineTempWide = false, hasHarvestLimit = true)

        fun forFormat(f: Int): Layout? = when (f) { 2025 -> L2025; 2026 -> L2026; else -> null }
    }
}

@Suppress("unused")
object PacketId {
    const val MOTION = 0
    const val SESSION = 1
    const val LAP = 2
    const val EVENT = 3
    const val PARTICIPANTS = 4
    const val SETUPS = 5
    const val TELEMETRY = 6
    const val STATUS = 7
    const val CLASSIFICATION = 8
    const val DAMAGE = 10
    const val HISTORY = 11
    const val MOTION_EX = 13
    const val TEL2 = 16
}
