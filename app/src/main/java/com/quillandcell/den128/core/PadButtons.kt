package com.quillandcell.den128.core

/** Bit positions = libretro RETRO_DEVICE_ID_JOYPAD_*, named after the console's own pad. */
object PadButtons {
    const val A = 1 shl 0        // bottom
    const val X = 1 shl 1        // left
    const val SELECT = 1 shl 2   // hotkeys only: the console pad has no Select
    const val START = 1 shl 3
    const val UP = 1 shl 4
    const val DOWN = 1 shl 5
    const val LEFT = 1 shl 6
    const val RIGHT = 1 shl 7
    const val B = 1 shl 8        // right
    const val Y = 1 shl 9        // top
    const val L1 = 1 shl 10      // C on arcade sticks
    const val R1 = 1 shl 11      // Z on arcade sticks
    const val L = 1 shl 12       // analog trigger
    const val R = 1 shl 13       // analog trigger
}
