package com.quillandcell.den128.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PvrImageTest {
    private fun file(layout: Int, w: Int, h: Int, data: ByteArray, format: Int = 1): ByteArray {
        val head = "GBIX".toByteArray() + le32(8) + ByteArray(8) + "PVRT".toByteArray() + le32(data.size + 8) +
            byteArrayOf(format.toByte(), layout.toByte(), 0, 0) + le16(w) + le16(h)
        return head + data
    }
    private fun le16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
    private fun le32(v: Int) = le16(v) + le16(v shr 16)
    private fun colour(x: Int, y: Int) = (x % 32 shl 11) or (y % 64 shl 5)
    private fun expect(p: PvrImage?) {
        checkNotNull(p)
        for (y in 0 until p.height) for (x in 0 until p.width)
            assertEquals("$x,$y", (255 shl 24) or ((x % 32) * 255 / 31 shl 16) or ((y % 64) * 255 / 63 shl 8), p.argb[y * p.width + x])
    }
    private fun twiddled(w: Int, h: Int, lead: Int = 0) = ByteArray(lead + w * h * 2).also { d ->
        for (y in 0 until h) for (x in 0 until w) { val i = lead + 2 * PvrImage.twiddle(x, y, w, h); d[i] = colour(x, y).toByte(); d[i + 1] = (colour(x, y) shr 8).toByte() }
    }

    @Test fun order() {   // the console's own order: down first, then right
        assertEquals(listOf(0, 1, 2, 3), listOf(0 to 0, 0 to 1, 1 to 0, 1 to 1).map { PvrImage.twiddle(it.first, it.second, 8, 8) })
        assertEquals(64, PvrImage.twiddle(8, 0, 16, 8)); assertEquals(64, PvrImage.twiddle(0, 8, 8, 16))
    }
    @Test fun squareRectangleAndCopies() {
        expect(PvrImage.decode(file(1, 32, 32, twiddled(32, 32))))
        expect(PvrImage.decode(file(0xD, 32, 16, twiddled(32, 16))))
        expect(PvrImage.decode(file(2, 32, 32, twiddled(32, 32, lead = 2 + 2 * (1 + 4 + 16 + 64 + 256)))))
        expect(PvrImage.decode(file(9, 32, 16, ByteArray(32 * 16 * 2).also { d -> for (y in 0 until 16) for (x in 0 until 32) { val i = 2 * (y * 32 + x); d[i] = colour(x, y).toByte(); d[i + 1] = (colour(x, y) shr 8).toByte() } })))
    }
    @Test fun blocks() {
        val book = ByteArray(2048); book[8 * 3 + 2] = 0x00; book[8 * 3 + 3] = 0xF8.toByte()   // block 3: lower left pixel red
        val p = PvrImage.decode(file(3, 16, 16, book + ByteArray(64) { 3 }))!!
        assertEquals(0xFFFF0000.toInt(), p.argb[16]); assertEquals(0xFF000000.toInt(), p.argb[1])
    }
    @Test fun badFiles() {
        assertNull(PvrImage.decode(ByteArray(0))); assertNull(PvrImage.decode("GBIX".toByteArray()))
        assertNull(PvrImage.decode(file(1, 32, 32, ByteArray(10)))); assertNull(PvrImage.decode(file(1, 33, 32, ByteArray(9999))))
        assertNull(PvrImage.decode(file(5, 32, 32, ByteArray(9999))))
        assertTrue(PvrImage.decode(file(1, 32, 32, ByteArray(2048)))!!.isBlank)
    }
}
