package com.quillandcell.den128.domain

/**
 * Visual memory card images: the raw 128 KB flash (256 blocks x 512 bytes). A formatted card has
 * its root block last, starting with sixteen 0x55 bytes. Also accepts .dcm dumps, which hold the
 * same data with the bytes of every 32-bit word reversed.
 */
object MemoryCardFormat {
    const val CARD_SIZE = 128 * 1024
    const val MAX_FILE = CARD_SIZE + 4096
    private const val ROOT = 255 * 512

    /** Returns the raw 128 KB card, or null if [bytes] isn't a memory card. */
    fun extract(bytes: ByteArray): ByteArray? {
        if (bytes.size != CARD_SIZE) return null
        if ((0 until 16).any { bytes[ROOT + it] != 0x55.toByte() }) return null
        // The word after the marker area holds the volume colours; the FAT location (254) is a
        // little-endian 16-bit value at root+0x46 in a raw image and swapped in a .dcm.
        fun le16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
        if (le16(bytes, ROOT + 0x46) == 254) return bytes
        val swapped = ByteArray(CARD_SIZE) { bytes[(it and 3.inv()) + 3 - (it and 3)] }
        return if (le16(swapped, ROOT + 0x46) == 254) swapped else null
    }
}
