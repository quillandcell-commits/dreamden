package com.quillandcell.den128.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quillandcell.den128.core.PadButtons
import com.quillandcell.den128.input.ControlGroup
import com.quillandcell.den128.input.Controls
import com.quillandcell.den128.input.ExtraButton
import com.quillandcell.den128.input.PadGeometry
import com.quillandcell.den128.input.PadState
import kotlin.math.hypot

/** Which extra controls the current game / controller type needs. */
data class TouchStyle(val arcade: Boolean = false, val secondStick: Boolean = false)

// ---- layout ------------------------------------------------------------------------------

private sealed interface Ctl {
    val group: ControlGroup
    val center: Offset
    data class Dpad(override val center: Offset, val radius: Float) : Ctl { override val group = ControlGroup.DPAD }
    data class Face(override val center: Offset, val spacing: Float, val btnRadius: Float, val hit: Float) : Ctl {
        override val group = ControlGroup.FACE
    }
    data class Stick(override val group: ControlGroup, override val center: Offset, val radius: Float, val knob: Float) : Ctl
    data class Button(override val group: ControlGroup, override val center: Offset, val size: Size, val bit: Int,
                      val label: String, val pad: Float) : Ctl {
        fun hit(p: Offset) = p.x in center.x - size.width / 2 - pad..center.x + size.width / 2 + pad &&
            p.y in center.y - size.height / 2 - pad..center.y + size.height / 2 + pad
    }
}

private data class Layout(val controls: List<Ctl>) {
    fun groupAt(p: Offset): ControlGroup? = controls.minByOrNull { (it.center - p).getDistance() }
        ?.takeIf { (it.center - p).getDistance() < groupRadius(it) * 1.3f }?.group
    /** True if [p] is on (or right beside) any control. */
    fun touches(p: Offset) = controls.any { c ->
        when (c) {
            is Ctl.Button -> c.hit(p)
            is Ctl.Face -> (c.center - p).getDistance() < c.spacing + c.btnRadius * 1.3f
            is Ctl.Dpad -> (c.center - p).getDistance() < c.radius * 1.3f
            is Ctl.Stick -> (c.center - p).getDistance() < c.radius * 1.25f
        }
    }
    private fun groupRadius(c: Ctl) = when (c) {
        is Ctl.Dpad -> c.radius; is Ctl.Face -> c.spacing + c.btnRadius; is Ctl.Stick -> c.radius
        is Ctl.Button -> maxOf(c.size.width, c.size.height)
    }
}

/** Anchor = fraction of the area + dp offset; then the user's own offset is added. */
private data class Anchor(val fx: Float, val fy: Float, val ox: Float, val oy: Float)

/** Landscape with enough height: everything stays in the black bars beside a 4:3 picture. */
private const val TALL_DP = 340f

private fun anchors(landscape: Boolean, tall: Boolean): Map<ControlGroup, Anchor> = if (landscape) mapOf(
    // stick above D-pad, like the real controller; side by side when that doesn't fit (big controls, small screen)
    ControlGroup.DPAD to if (tall) Anchor(0f, 1f, 98f, -74f) else Anchor(0f, 1f, 218f, -70f),
    ControlGroup.LSTICK to if (tall) Anchor(0f, 1f, 98f, -205f) else Anchor(0f, 1f, 98f, -158f),
    ControlGroup.FACE to Anchor(1f, 1f, -112f, -150f),
    ControlGroup.RSTICK to Anchor(1f, 1f, -230f, -68f),
    ControlGroup.LSHOULDER to Anchor(0f, 0f, 72f, 60f),
    ControlGroup.RSHOULDER to Anchor(1f, 0f, -72f, 78f),
    ControlGroup.START_SELECT to if (tall) Anchor(1f, 1f, -112f, -34f) else Anchor(0.5f, 1f, 0f, -26f),
    // Top row, just inside R: clear of the triggers, face buttons and menu at 0.7×..1.4×.
    ControlGroup.EXTRA to Anchor(1f, 0f, -180f, 84f),
) else mapOf(
    ControlGroup.DPAD to Anchor(0.5f, 1f, -78f, -70f),
    ControlGroup.FACE to Anchor(1f, 0.5f, -100f, 24f),
    ControlGroup.LSTICK to Anchor(0f, 0.5f, 100f, 24f),
    ControlGroup.RSTICK to Anchor(0.5f, 1f, 78f, -70f),
    ControlGroup.LSHOULDER to Anchor(0f, 0f, 60f, 34f),
    ControlGroup.RSHOULDER to Anchor(1f, 0f, -60f, 34f),
    ControlGroup.START_SELECT to Anchor(0.5f, 0f, 0f, 30f),
    // Top centre, under START: never reaches R (which hugs the right edge) at any size.
    ControlGroup.EXTRA to Anchor(0.5f, 0f, 0f, 108f),
)

private fun buildLayout(w: Float, h: Float, d: Density, c: Controls, landscape: Boolean, layout2: TouchStyle): Layout {
    val s = c.scale
    fun dp(v: Float) = v * s * d.density          // scaled control geometry
    fun rawDp(v: Float) = v * d.density           // user offsets are not scaled
    fun pos(g: ControlGroup): Offset {
        val a = anchors(landscape, tall = h / (s * d.density) >= TALL_DP).getValue(g)
        val (ux, uy) = c.offset(landscape, g)
        return Offset(w * a.fx + dp(a.ox) + rawDp(ux), h * a.fy + dp(a.oy) + rawDp(uy))
    }
    val out = mutableListOf<Ctl>()
    out += Ctl.Dpad(pos(ControlGroup.DPAD), dp(66f))
    out += Ctl.Face(pos(ControlGroup.FACE), dp(46f), dp(25f), dp(34f))
    out += Ctl.Stick(ControlGroup.LSTICK, pos(ControlGroup.LSTICK), dp(54f), dp(26f))
    if (layout2.secondStick) out += Ctl.Stick(ControlGroup.RSTICK, pos(ControlGroup.RSTICK), dp(50f), dp(24f))
    val trigger = Size(dp(78f), dp(46f))
    out += Ctl.Button(ControlGroup.LSHOULDER, pos(ControlGroup.LSHOULDER), trigger, PadButtons.L, "L", dp(8f))
    out += Ctl.Button(ControlGroup.RSHOULDER, pos(ControlGroup.RSHOULDER), trigger, PadButtons.R, "R", dp(8f))
    if (layout2.arcade) {   // C and Z sit under the triggers, within reach of the face buttons
        val small6 = Size(dp(56f), dp(34f))
        out += Ctl.Button(ControlGroup.LSHOULDER, pos(ControlGroup.LSHOULDER) + Offset(0f, dp(46f)), small6, PadButtons.L1, "C", dp(4f))
        out += Ctl.Button(ControlGroup.RSHOULDER, pos(ControlGroup.RSHOULDER) + Offset(0f, dp(46f)), small6, PadButtons.R1, "Z", dp(4f))
    }
    val small = Size(dp(64f), dp(28f))
    pos(ControlGroup.START_SELECT).let {
        out += Ctl.Button(ControlGroup.START_SELECT, it, small, PadButtons.START, "START", dp(8f))
    }
    if (c.extraButton != ExtraButton.OFF) {
        out += Ctl.Button(ControlGroup.EXTRA, pos(ControlGroup.EXTRA), Size(dp(76f), dp(32f)), EXTRA_BIT,
            c.extraButton.label, dp(6f))
    }
    return Layout(out)
}


private const val EXTRA_BIT = 1 shl 29    // overlay-only: the combo / turbo button, expanded below

// ---- composable --------------------------------------------------------------------------

/**
 * Material-styled pad overlay. All pointers are handled together, so you can slide
 * from button to button, roll a thumb across two face buttons, hold a shoulder while
 * steering, and grab a stick anywhere on its base.
 */
@Composable
fun TouchController(
    controls: Controls,
    landscape: Boolean,
    layout2: TouchStyle,
    editing: Boolean,
    onState: (PadState) -> Unit,
    /** Light gun: a finger on the picture, away from every control. Position in this overlay's pixels; null = lifted. */
    onAim: ((Offset?) -> Unit)? = null,
    onHaptic: () -> Unit,
    onMoveGroup: (ControlGroup, Float, Float) -> Unit,
    onMoveFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val localDensity = LocalDensity.current
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val layout = remember(w, h, controls, landscape, layout2, localDensity) {
            buildLayout(w, h, localDensity, controls, landscape, layout2)
        }
        val currentLayout by rememberUpdatedState(layout)
        val currentEditing by rememberUpdatedState(editing)
        val currentExtra by rememberUpdatedState(controls.extraButton)
        val cb by rememberUpdatedState(Callbacks(onState, onAim, onHaptic, onMoveGroup, onMoveFinished, controls.haptics))

        // Leaving composition mid-touch (rotation, overlay auto-hidden when a controller connects)
        // cancels pointerInput without a final event: release everything explicitly.
        DisposableEffect(Unit) { onDispose { cb.onState(PadState()) } }

        var pressed by remember { mutableIntStateOf(0) }
        var knobs by remember { mutableStateOf(mapOf<ControlGroup, Offset>()) }

        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                val pointers = HashMap<PointerId, Touch>()
                var lastSent = PadState()
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent()
                        val lay = currentLayout
                        for (c in ev.changes) {
                            if (c.changedToDown()) {
                                val stick = lay.controls.filterIsInstance<Ctl.Stick>()
                                    .firstOrNull { (it.center - c.position).getDistance() <= it.radius * 1.25f }?.group
                                val aim = cb.onAim != null && !currentEditing && stick == null && !lay.touches(c.position)
                                pointers[c.id] = Touch(c.position, stick, if (currentEditing) lay.groupAt(c.position) else null, aim)
                            } else if (c.pressed) {
                                val t = pointers[c.id]
                                if (t != null) {
                                    if (currentEditing && t.editGroup != null) {
                                        val delta = c.position - t.pos
                                        cb.onMoveGroup(t.editGroup, delta.x / localDensity.density, delta.y / localDensity.density)
                                    }
                                    t.pos = c.position
                                }
                            }
                            if (!c.pressed) {
                                val t = pointers.remove(c.id)
                                if (t?.editGroup != null) cb.onMoveFinished()   // drag ended: persist once
                            }
                            c.consume()
                        }
                        if (currentEditing) { if (lastSent != PadState()) { lastSent = PadState(); cb.onState(lastSent) }; pressed = 0; continue }

                        // ---- evaluate every live pointer against the layout ----
                        var mask = 0
                        val knobOut = HashMap<ControlGroup, Offset>()
                        var left = 0 to 0
                        var right = 0 to 0
                        cb.onAim?.invoke(pointers.values.firstOrNull { it.aim }?.pos)
                        for (t in pointers.values) {
                            if (t.aim) continue
                            if (t.stick != null) {
                                val st = lay.controls.filterIsInstance<Ctl.Stick>().firstOrNull { it.group == t.stick } ?: continue
                                val d = t.pos - st.center
                                val v = PadGeometry.stickValue(d.x, d.y, st.radius)
                                if (t.stick == ControlGroup.LSTICK) left = v else right = v
                                knobOut[t.stick] = Offset(v.first / 32767f * st.radius, v.second / 32767f * st.radius)
                                continue
                            }
                            for (ctl in lay.controls) {
                                mask = mask or when (ctl) {
                                    is Ctl.Dpad -> {
                                        val d = t.pos - ctl.center
                                        if (d.getDistance() <= ctl.radius * 1.3f) PadGeometry.dpadMask(d.x, d.y, ctl.radius) else 0
                                    }
                                    is Ctl.Face -> {
                                        val d = t.pos - ctl.center
                                        PadGeometry.faceMask(d.x, d.y, ctl.spacing, ctl.hit)
                                    }
                                    is Ctl.Button -> if (ctl.hit(t.pos)) ctl.bit else 0
                                    is Ctl.Stick -> 0
                                }
                            }
                        }
                        val newly = mask and pressed.inv()
                        if (newly != 0 && cb.haptics) cb.onHaptic()
                        pressed = mask
                        knobs = knobOut
                        var buttons = mask and EXTRA_BIT.inv()
                        var turbo = 0
                        if (mask and EXTRA_BIT != 0) {
                            val x = currentExtra
                            if (x.turbo) turbo = x.mask else buttons = buttons or x.mask
                        }
                        val state = PadState(buttons, left.first, left.second, right.first, right.second, turbo)
                        if (state != lastSent) { lastSent = state; cb.onState(state) }
                    }
                }
            }
        ) {
            val alpha = controls.opacity
            for (ctl in layout.controls) drawControl(ctl, pressed, knobs, alpha, editing, measurer)
        }
    }
}

private class Touch(var pos: Offset, val stick: ControlGroup?, val editGroup: ControlGroup?, val aim: Boolean = false)

private data class Callbacks(
    val onState: (PadState) -> Unit,
    val onAim: ((Offset?) -> Unit)?,
    val onHaptic: () -> Unit,
    val onMoveGroup: (ControlGroup, Float, Float) -> Unit,
    val onMoveFinished: () -> Unit,
    val haptics: Boolean,
)

// ---- drawing ------------------------------------------------------------------------------

private fun DrawScope.drawControl(
    ctl: Ctl, pressed: Int, knobs: Map<ControlGroup, Offset>, alpha: Float, editing: Boolean,
    measurer: androidx.compose.ui.text.TextMeasurer,
) {
    val base = Color.White.copy(alpha = 0.16f * alpha / 0.6f)
    val line = Color.White.copy(alpha = (0.75f * alpha / 0.6f).coerceAtMost(1f))
    val hot = Color.White.copy(alpha = (0.55f * alpha / 0.6f).coerceAtMost(0.9f))
    val stroke = Stroke(width = 2.dp.toPx())
    if (editing) {
        drawCircle(Color(0xFF9FC6FF).copy(alpha = 0.35f), radius = 10.dp.toPx(), center = ctl.center)
    }
    when (ctl) {
        is Ctl.Dpad -> {
            val r = ctl.radius
            drawCircle(base, r, ctl.center)
            val arm = r * 0.36f
            val dirs = listOf(PadButtons.UP to Offset(0f, -1f), PadButtons.DOWN to Offset(0f, 1f),
                PadButtons.LEFT to Offset(-1f, 0f), PadButtons.RIGHT to Offset(1f, 0f))
            for ((bit, v) in dirs) {
                val c = ctl.center + v * (r * 0.52f)
                val sz = if (v.x == 0f) Size(arm * 1.25f, r * 0.62f) else Size(r * 0.62f, arm * 1.25f)
                drawRoundRect(if (pressed and bit != 0) hot else base, c - Offset(sz.width / 2, sz.height / 2), sz,
                    CornerRadius(6.dp.toPx()))
                // arrow
                val tip = ctl.center + v * (r * 0.78f)
                val back = ctl.center + v * (r * 0.58f)
                val perp = Offset(-v.y, v.x) * (r * 0.12f)
                drawPath(Path().apply { moveTo(tip.x, tip.y); lineTo(back.x + perp.x, back.y + perp.y); lineTo(back.x - perp.x, back.y - perp.y); close() }, line)
            }
            drawCircle(line, r, ctl.center, style = stroke)
        }
        is Ctl.Face -> {
            for ((bit, fx, fy) in PadGeometry.FACE_LAYOUT) {
                val c = ctl.center + Offset(fx, fy) * ctl.spacing
                val on = pressed and bit != 0
                drawCircle(if (on) hot else base, ctl.btnRadius, c)
                drawCircle(line, ctl.btnRadius, c, style = stroke)
                drawFaceLetter(bit, c, alpha, measurer)
            }
        }
        is Ctl.Stick -> {
            drawCircle(base, ctl.radius, ctl.center)
            drawCircle(line, ctl.radius, ctl.center, style = Stroke(1.5f.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f.dp.toPx(), 6f.dp.toPx()))))
            val k = ctl.center + (knobs[ctl.group] ?: Offset.Zero)
            drawCircle(hot, ctl.knob, k)
            drawCircle(line, ctl.knob, k, style = stroke)
        }
        is Ctl.Button -> {
            val tl = ctl.center - Offset(ctl.size.width / 2, ctl.size.height / 2)
            val on = pressed and ctl.bit != 0
            drawRoundRect(if (on) hot else base, tl, ctl.size, CornerRadius(ctl.size.height / 2))
            drawRoundRect(line, tl, ctl.size, CornerRadius(ctl.size.height / 2), style = stroke)
            val text = measurer.measure(ctl.label, TextStyle(color = line, fontSize = if (ctl.label.length > 2) 10.sp else 14.sp,
                fontWeight = FontWeight.Bold))
            drawText(text, topLeft = ctl.center - Offset(text.size.width / 2f, text.size.height / 2f))
        }
    }
}

private fun DrawScope.drawFaceLetter(bit: Int, c: Offset, alpha: Float, measurer: androidx.compose.ui.text.TextMeasurer) {
    val (label, tint) = when (bit) {
        PadButtons.A -> "A" to Color(0xFFFF9C8F)
        PadButtons.B -> "B" to Color(0xFF9FC6FF)
        PadButtons.X -> "X" to Color(0xFFFFD98A)
        else -> "Y" to Color(0xFFA6E3B0)
    }
    val t = measurer.measure(label, TextStyle(color = tint.copy(alpha = (alpha / 0.6f).coerceAtMost(1f)), fontSize = 18.sp, fontWeight = FontWeight.Bold))
    drawText(t, topLeft = c - Offset(t.size.width / 2f, t.size.height / 2f))
}

