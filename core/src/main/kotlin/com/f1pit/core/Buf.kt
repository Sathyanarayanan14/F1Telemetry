package com.f1pit.core

/** Little-endian reader over a received UDP datagram. All offsets are absolute. */
class Buf(val b: ByteArray, val len: Int = b.size) {
    fun u8(o: Int): Int = b[o].toInt() and 0xFF
    fun i8(o: Int): Int = b[o].toInt()
    fun u16(o: Int): Int = u8(o) or (u8(o + 1) shl 8)
    fun i16(o: Int): Int = u16(o).toShort().toInt()
    fun u32(o: Int): Long = u16(o).toLong() or (u16(o + 2).toLong() shl 16)
    fun f32(o: Int): Float = java.lang.Float.intBitsToFloat(u32(o).toInt())
    fun u64(o: Int): Long = u32(o) or (u32(o + 4) shl 32)
    fun str(o: Int, n: Int): String {
        var e = o
        while (e < o + n && b[e].toInt() != 0) e++
        return String(b, o, e - o, Charsets.UTF_8)
    }
}

/** Little-endian writer, used by the demo simulator and the tests. */
class Wr(val b: ByteArray) {
    fun u8(o: Int, v: Int) { b[o] = v.toByte() }
    fun i8(o: Int, v: Int) { b[o] = v.toByte() }
    fun u16(o: Int, v: Int) { b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte() }
    fun i16(o: Int, v: Int) = u16(o, v and 0xFFFF)
    fun u32(o: Int, v: Long) { u16(o, (v and 0xFFFF).toInt()); u16(o + 2, ((v shr 16) and 0xFFFF).toInt()) }
    fun f32(o: Int, v: Float) = u32(o, java.lang.Float.floatToRawIntBits(v).toLong() and 0xFFFFFFFFL)
    fun u64(o: Int, v: Long) { u32(o, v and 0xFFFFFFFFL); u32(o + 4, (v ushr 32) and 0xFFFFFFFFL) }
    fun str(o: Int, n: Int, s: String) {
        val bytes = s.toByteArray(Charsets.UTF_8)
        for (i in 0 until n) b[o + i] = if (i < bytes.size && i < n - 1) bytes[i] else 0
    }
}
