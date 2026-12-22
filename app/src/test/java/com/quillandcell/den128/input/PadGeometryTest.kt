package com.quillandcell.den128.input

import com.quillandcell.den128.core.PadButtons as B
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PadGeometryTest {
    @Test fun dpadEightWayAndDeadZone() {
        assertEquals(0, PadGeometry.dpadMask(2f, 2f, 100f))
        assertEquals(B.UP, PadGeometry.dpadMask(0f, -60f, 100f))
        assertEquals(B.RIGHT, PadGeometry.dpadMask(60f, 5f, 100f))
        assertEquals(B.DOWN or B.LEFT, PadGeometry.dpadMask(-50f, 50f, 100f))
        assertEquals(B.UP or B.RIGHT, PadGeometry.dpadMask(45f, -45f, 100f))
    }

    @Test fun faceButtonsAndRollingThumb() {
        assertEquals(B.A, PadGeometry.faceMask(0f, 48f, 48f, 36f))
        assertEquals(B.Y, PadGeometry.faceMask(3f, -50f, 48f, 36f))
        // between A and B -> both (thumb roll)
        assertEquals(B.A or B.B, PadGeometry.faceMask(24f, 24f, 48f, 36f))
        assertEquals(0, PadGeometry.faceMask(0f, 0f, 48f, 36f))
    }

    @Test fun touchStickClampsToBase() {
        assertEquals(32767 to 0, PadGeometry.stickValue(500f, 0f, 50f))
        assertEquals(0 to -16383, PadGeometry.stickValue(0f, -25f, 50f))   // half deflection
        val (x, y) = PadGeometry.stickValue(100f, 100f, 50f)
        assertTrue(x in 23160..23180 && y in 23160..23180)   // 45 degrees on the rim
    }

    @Test fun physicalStickDeadZoneIsRadialAndRescaled() {
        assertEquals(0 to 0, PadGeometry.physicalStick(0.1f, 0.1f))
        assertEquals(32767 to 0, PadGeometry.physicalStick(1f, 0f))
        val (x, _) = PadGeometry.physicalStick(0.2f, 0f)
        assertTrue(x in 1..3000)   // just past the dead zone = small, not a jump
    }

    @Test fun oppositeDirectionsCancel() {
        assertEquals(B.UP, PadGeometry.cleanDpad(B.LEFT or B.RIGHT or B.UP))
        assertEquals(B.A, PadGeometry.cleanDpad(B.UP or B.DOWN or B.A))
    }

    @Test fun mixerMergesAndOnlySendsChanges() {
        val sent = mutableListOf<Pair<Int, PadState>>()
        val mixer = InputMixer { port, s -> sent += port to s }
        mixer.setTouch(PadState(buttons = B.A))
        mixer.setPhysical(0, PadState(buttons = B.START, lx = 1000))
        mixer.setPhysical(0, PadState(buttons = B.START, lx = 1000))   // duplicate: not re-sent
        assertEquals(2, sent.size)
        assertEquals(B.A or B.START, sent.last().second.buttons)
        assertEquals(1000, sent.last().second.lx)
        mixer.setPhysical(1, PadState(buttons = B.B))
        assertEquals(1, sent.last().first)
    }

    @Test fun turboPulsesOnAndOff() {
        val seen = mutableListOf<Int>()
        val mixer = InputMixer { _, s -> seen += s.buttons }
        mixer.setTouch(PadState(turbo = B.A))
        mixer.tick(); mixer.tick()
        assertEquals(listOf(B.A, 0, B.A), seen)
    }

    @Test fun dpadCanDriveTheStickAndBack() {
        var last = PadState()
        InputMixer(dpadAsStick = { true }) { _, s -> last = s }.setTouch(PadState(buttons = B.RIGHT))
        assertEquals(32767, last.lx)
        InputMixer(stickAsDpad = { true }) { _, s -> last = s }.setTouch(PadState(ly = -30000))
        assertEquals(B.UP, last.buttons)
    }
}
