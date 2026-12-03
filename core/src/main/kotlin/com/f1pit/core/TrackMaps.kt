package com.f1pit.core

import kotlin.math.hypot

/**
 * Preloaded closed-loop track layouts for EA F1 25 + 2026 Season Pack DLC.
 * Coordinates are in meters on the (x, z) ground plane with index 0 at start/finish.
 * Circuits marked [worldAligned] = true use EA F1 25 exact UDP world coordinates;
 * circuits marked false (GeoJSON-sourced: Hockenheim, Sochi, Madrid) project cars via [projectAtFraction].
 */
object TrackMaps {

    class TrackData(
        val id: Int,
        val worldAligned: Boolean,
        val xs: FloatArray,
        val zs: FloatArray,
    ) {
        val minX: Float = xs.minOrNull() ?: 0f
        val maxX: Float = xs.maxOrNull() ?: 0f
        val minZ: Float = zs.minOrNull() ?: 0f
        val maxZ: Float = zs.maxOrNull() ?: 0f
        val cumLen: FloatArray = FloatArray(xs.size + 1).apply {
            val n = xs.size
            for (i in 0 until n) {
                val j = (i + 1) % n
                this[i + 1] = this[i] + hypot(xs[j] - xs[i], zs[j] - zs[i])
            }
        }
        val totalLen: Float get() = cumLen.lastOrNull() ?: 0f

        fun inWorldBounds(x: Float, z: Float, marginM: Float = 400f): Boolean =
            worldAligned && x in (minX - marginM)..(maxX + marginM) && z in (minZ - marginM)..(maxZ + marginM)

        /** Interpolate (x, z) along the closed circuit at normalized lap progress [0f, 1f). */
        fun projectAtFraction(frac: Float): Pair<Float, Float> {
            val n = xs.size
            if (n == 0) return 0f to 0f
            val tot = totalLen
            if (tot <= 1e-3f) return xs[0] to zs[0]
            val wrapped = ((frac % 1f) + 1f) % 1f
            val target = wrapped * tot
            var lo = 0
            var hi = n
            while (lo < hi) {
                val mid = (lo + hi) / 2
                if (cumLen[mid] <= target) lo = mid + 1 else hi = mid
            }
            val i = (lo - 1).coerceIn(0, n - 1)
            val j = (i + 1) % n
            val seg = cumLen[i + 1] - cumLen[i]
            val t = if (seg > 1e-4f) ((target - cumLen[i]) / seg).coerceIn(0f, 1f) else 0f
            return (xs[i] + (xs[j] - xs[i]) * t) to (zs[i] + (zs[j] - zs[i]) * t)
        }
    }

    val ALL: Map<Int, TrackData> by lazy {
        LinkedHashMap<Int, TrackData>(36).apply {
            putAll(TrackMapsPart1.entries())
            putAll(TrackMapsPart2.entries())
            putAll(TrackMapsPart3.entries())
            putAll(TrackMapsPart4.entries())
            putAll(TrackMapsPart5.entries())
            putAll(TrackMapsPart6.entries())
        }
    }

    fun forTrack(trackId: Int): TrackData? = ALL[trackId]
}
