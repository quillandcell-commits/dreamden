package com.quillandcell.den128.domain

/** Decodes the console's .PVR texture format, used for the label picture on discs. Pure, unit-tested. */
class PvrImage(val width: Int, val height: Int, val argb: IntArray) {
    companion object {
        fun decode(d: ByteArray): PvrImage? = try { decodeOrThrow(d) } catch (e: IndexOutOfBoundsException) { null }

        private fun decodeOrThrow(d: ByteArray): PvrImage? {
            fun u8(i: Int) = d[i].toInt() and 0xFF
            fun u16(i: Int) = u8(i) or (u8(i + 1) shl 8)
            fun u32(i: Int) = u16(i) or (u16(i + 2) shl 16)
            fun tag(i: Int, s: String) = i + 4 <= d.size && String(d, i, 4, Charsets.ISO_8859_1) == s
            var p = 0
            if (tag(0, "GBIX")) { val n = u32(4); if (n !in 0..64) return null; p = 8 + n }
            if (!tag(p, "PVRT")) return null
            val format = u8(p + 8); val layout = u8(p + 9)
            val w = u16(p + 12); val h = u16(p + 14)
            if (w !in 8..1024 || h !in 8..1024 || w and (w - 1) != 0 || h and (h - 1) != 0 || format > 2) return null
            val at = p + 16
            val out = IntArray(w * h)
            fun colour(i: Int) = color(u16(i), format)
            when (layout) {
                1, 2, 0xD -> {   // twiddled: square, square with smaller copies first, rectangle
                    if (layout != 0xD && w != h) return null
                    val base = at + if (layout == 2) 2 + 2 * ((w * w - 1) / 3) else 0
                    for (y in 0 until h) for (x in 0 until w) out[y * w + x] = colour(base + 2 * twiddle(x, y, w, h))
                }
                3, 4 -> {        // 256 blocks of 2x2 pixels, then one byte per block
                    if (w != h) return null
                    val half = w / 2
                    val base = at + 2048 + if (layout == 4) 1 + (half * half - 1) / 3 else 0
                    for (y in 0 until h) for (x in 0 until w) {
                        val block = u8(base + twiddle(x / 2, y / 2, half, half))
                        out[y * w + x] = colour(at + block * 8 + 2 * ((y and 1) or ((x and 1) shl 1)))
                    }
                }
                9 -> for (i in out.indices) out[i] = colour(at + 2 * i)   // plain rows
                else -> return null
            }
            return PvrImage(w, h, out)
        }

        /** Position of (x, y) in the console's Z-shaped pixel order; longer sides repeat square blocks. */
        fun twiddle(x: Int, y: Int, w: Int, h: Int): Int {
            val side = minOf(w, h)
            var r = 0
            var bit = 0
            while ((1 shl bit) < side) {
                r = r or (((y shr bit) and 1) shl (2 * bit)) or (((x shr bit) and 1) shl (2 * bit + 1))
                bit++
            }
            return r + (x / side + y / side) * side * side
        }

        private fun color(c: Int, format: Int): Int {
            fun up(v: Int, bits: Int) = v * 255 / ((1 shl bits) - 1)
            return when (format) {
                0 -> argb(if (c and 0x8000 != 0) 255 else 0, up(c shr 10 and 31, 5), up(c shr 5 and 31, 5), up(c and 31, 5))
                1 -> argb(255, up(c shr 11 and 31, 5), up(c shr 5 and 63, 6), up(c and 31, 5))
                else -> argb(up(c shr 12 and 15, 4), up(c shr 8 and 15, 4), up(c shr 4 and 15, 4), up(c and 15, 4))
            }
        }
        private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** An empty or one-colour picture is no use as a cover. */
    val isBlank: Boolean get() {
        val seen = HashSet<Int>()
        for (i in argb.indices step maxOf(1, argb.size / 4096)) { if (argb[i] ushr 24 > 40) seen += argb[i] and 0xF0F0F0; if (seen.size > 6) return false }
        return true
    }
}
