package com.quillandcell.den128.input

import com.quillandcell.den128.core.PadButtons

/** One pad's live state as the core sees it. Sticks are -32767..32767 (y down = positive). */
data class PadState(
    val buttons: Int = 0,
    val lx: Int = 0, val ly: Int = 0,
    val rx: Int = 0, val ry: Int = 0,
    /** Touch overlay only: buttons held on a TURBO button; the mixer pulses them on and off. */
    val turbo: Int = 0,
    /** Analog triggers, 0..32767. A held [PadButtons.L]/[PadButtons.R] bit means fully pressed. */
    val lt: Int = 0, val rt: Int = 0,
)

/**
 * Merges the touch overlay (always port 1 / index 0) with up to four physical
 * controllers, and pushes only changes to the emulator. Thread-confined to the
 * main thread (touch + KeyEvent/MotionEvent callbacks all arrive there).
 */
class InputMixer(
    /** Player preferences read on every change: D-pad drives the stick / stick presses the D-pad. */
    private val dpadAsStick: () -> Boolean = { false },
    private val stickAsDpad: () -> Boolean = { false },
    private val sink: (port: Int, PadState) -> Unit,
) {
    private var touch = PadState()
    private val physical = Array(PORTS) { PadState() }
    private val sent = arrayOfNulls<PadState>(PORTS)
    private var turboPhase = false

    fun setTouch(state: PadState) {
        if (state.turbo != 0 && touch.turbo == 0) turboPhase = true   // first press lands immediately
        touch = state
        flush(0)
    }
    fun setPhysical(port: Int, state: PadState) {
        if (port !in 0 until PORTS) return
        physical[port] = state
        flush(port)
    }

    /** Call periodically (~25 Hz): drives turbo. */
    fun tick() {
        // Turbo: press on one tick, release on the next (~12 presses/s at the 25 Hz ticker).
        if (touch.turbo != 0) { turboPhase = !turboPhase; flush(0) } else turboPhase = false
    }

    fun releaseAll() {
        touch = PadState()
        physical.fill(PadState())
        for (p in 0 until PORTS) flush(p)
    }

    private fun merged(port: Int): PadState {
        val p = physical[port]
        if (port != 0) return linked(p)
        var buttons = PadGeometry.cleanDpad(p.buttons or touch.buttons)
        if (touch.turbo != 0 && turboPhase) buttons = buttons or touch.turbo
        // a moved physical stick wins over the touch stick, per stick
        val left = if (p.lx != 0 || p.ly != 0) p.lx to p.ly else touch.lx to touch.ly
        val right = if (p.rx != 0 || p.ry != 0) p.rx to p.ry else touch.rx to touch.ry
        return linked(PadState(buttons, left.first, left.second, right.first, right.second,   // turbo already folded in
            lt = maxOf(p.lt, touch.lt), rt = maxOf(p.rt, touch.rt)))
    }

    private fun linked(s: PadState): PadState {
        var out = s
        if (dpadAsStick() && s.lx == 0 && s.ly == 0) {
            val x = (if (s.buttons and PadButtons.RIGHT != 0) 1 else 0) - (if (s.buttons and PadButtons.LEFT != 0) 1 else 0)
            val y = (if (s.buttons and PadButtons.DOWN != 0) 1 else 0) - (if (s.buttons and PadButtons.UP != 0) 1 else 0)
            val k = if (x != 0 && y != 0) 23170 else 32767
            out = out.copy(lx = x * k, ly = y * k)
        }
        if (stickAsDpad()) {
            var b = out.buttons
            if (s.lx > STICK_PRESS) b = b or PadButtons.RIGHT
            if (s.lx < -STICK_PRESS) b = b or PadButtons.LEFT
            if (s.ly > STICK_PRESS) b = b or PadButtons.DOWN
            if (s.ly < -STICK_PRESS) b = b or PadButtons.UP
            out = out.copy(buttons = PadGeometry.cleanDpad(b))
        }
        return out
    }

    private fun flush(port: Int) {
        val m = merged(port)
        if (m != sent[port]) { sent[port] = m; sink(port, m) }
    }

    companion object {
        const val PORTS = 4
        const val STICK_PRESS = 14000
    }
}
