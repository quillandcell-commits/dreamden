package com.quillandcell.den128.input

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Groups of on-screen controls the user can move in the layout editor. */
enum class ControlGroup { DPAD, FACE, LSTICK, RSTICK, LSHOULDER, RSHOULDER, START_SELECT, EXTRA }

/** "Continue where you left off?" behaviour when a game with an auto-save starts. */
enum class AutoResume { ASK, ALWAYS, OFF }

/**
 * The optional extra on-screen button: presses several buttons at once (combo), or
 * auto-repeats one face button while held (turbo). 
 */
enum class ExtraButton(val label: String, val mask: Int, val turbo: Boolean) {
    OFF("Off", 0, false),
    L_R("L+R", com.quillandcell.den128.core.PadButtons.L or com.quillandcell.den128.core.PadButtons.R, false),
    A_B("A+B", com.quillandcell.den128.core.PadButtons.A or com.quillandcell.den128.core.PadButtons.B, false),
    A_X("A+X", com.quillandcell.den128.core.PadButtons.A or com.quillandcell.den128.core.PadButtons.X, false),
    B_Y("B+Y", com.quillandcell.den128.core.PadButtons.B or com.quillandcell.den128.core.PadButtons.Y, false),
    X_Y("X+Y", com.quillandcell.den128.core.PadButtons.X or com.quillandcell.den128.core.PadButtons.Y, false),
    TURBO_A("Turbo A", com.quillandcell.den128.core.PadButtons.A, true),
    TURBO_B("Turbo B", com.quillandcell.den128.core.PadButtons.B, true),
    TURBO_X("Turbo X", com.quillandcell.den128.core.PadButtons.X, true),
    TURBO_Y("Turbo Y", com.quillandcell.den128.core.PadButtons.Y, true);

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: OFF
    }
}

data class Controls(
    val opacity: Float = 0.6f,          // 0.2 .. 1
    val scale: Float = 1f,              // 0.7 .. 1.4
    val haptics: Boolean = true,        // tick on touch-button press
    val rumbleOnPhone: Boolean = true,  // game rumble -> phone vibrator when no controller rumble
    val hideWithController: Boolean = true,
    val rewind: Boolean = false,        // capture rewind history while playing (costs a little CPU/RAM)
    val smooth: Boolean = true,         // bilinear filtering of the game picture
    /** The player's defaults for every game ([com.quillandcell.den128.core.GameOptions.encode]). */
    val gameDefaults: String = "",
    val dpadAsStick: Boolean = false,   // D-pad also moves the stick (games that only read the stick)
    val stickAsDpad: Boolean = false,   // stick also presses the D-pad (fighting games)
    val deadZone: Float = 0.15f,        // controller stick dead zone, 0.05 .. 0.4
    val arcadeTouch: Boolean = false,   // on-screen C and Z buttons
    val aspect: String = "ORIGINAL",    // AspectMode name
    val ffSpeed: Int = 3,               // fast-forward multiplier, 2..4
    val showFps: Boolean = false,       // small fps counter over the game
    val quickButtons: Boolean = false,  // on-screen Save / Load buttons (slot 1)
    val autoResume: AutoResume = AutoResume.ASK,
    val nintendoLayout: Boolean = false, // swap A/B and X/Y for Nintendo-style controllers
    /** Custom controller mapping: Android key code -> console button bit (0 = does nothing). Wins over the defaults. */
    val keyMap: Map<Int, Int> = emptyMap(),
    val extraButton: ExtraButton = ExtraButton.OFF,
    /** v1.1: saved mapping per physical controller, keyed by InputDevice.descriptor. */
    val profiles: Map<String, PadProfile> = emptyMap(),
    /** dp offsets from the default position, keyed "<p|l>:<GROUP>" (portrait / landscape layouts). */
    val offsets: Map<String, Pair<Float, Float>> = emptyMap(),
) {
    fun offset(landscape: Boolean, g: ControlGroup) = offsets[key(landscape, g)] ?: (0f to 0f)

    /**
     * The mapping to use for one controller: its own profile if it has one, else the defaults
     * (the global Nintendo toggle and remap). Everything else is unchanged.
     */
    fun forDevice(descriptor: String?): Controls {
        val p = descriptor?.let { profiles[it] } ?: return this
        return copy(nintendoLayout = p.nintendoLayout, keyMap = p.keyMap)
    }

    /** Writes a mapping change to [descriptor]'s profile (created from the defaults), or the defaults if null. */
    fun withMapping(descriptor: String?, name: String?, nintendo: Boolean, map: Map<Int, Int>): Controls =
        if (descriptor == null) copy(nintendoLayout = nintendo, keyMap = map)
        else copy(profiles = profiles + (descriptor to PadProfile(name ?: profiles[descriptor]?.name ?: "Controller", nintendo, map)))
    companion object {
        fun key(landscape: Boolean, g: ControlGroup) = (if (landscape) "l:" else "p:") + g.name
    }
}

/** A controller's own button mapping (v1.1). */
data class PadProfile(val name: String, val nintendoLayout: Boolean, val keyMap: Map<Int, Int>) {
    fun encode(descriptor: String): String =
        listOf(descriptor, name.replace(SEP, ' '), if (nintendoLayout) "1" else "0",
            keyMap.entries.joinToString(",") { "${it.key}=${it.value}" }).joinToString(SEP.toString())

    companion object {
        private const val SEP = '\u001F'
        fun decode(s: String): Pair<String, PadProfile>? {
            val f = s.split(SEP)
            if (f.size != 4 || f[0].isEmpty()) return null
            val map = f[3].split(',').mapNotNull { e ->
                val k = e.substringBefore('=').toIntOrNull(); val v = e.substringAfter('=').toIntOrNull()
                if (k != null && v != null) k to v else null
            }.toMap()
            return f[0] to PadProfile(f[1], f[2] == "1", map)
        }
    }
}

/** Global on-screen controller settings (SharedPreferences; tiny and synchronous-safe). */
class ControlsSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("controls", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Controls> = _state.asStateFlow()

    /** In-memory only (slider drags); follow with [persist]. */
    fun preview(transform: (Controls) -> Controls) { _state.value = transform(_state.value) }

    fun update(transform: (Controls) -> Controls) {
        val next = transform(_state.value)
        _state.value = next
        save(next)
    }

    /** Live drag: updates the in-memory state only (called per pointer move). Call [persist] when the drag ends. */
    fun moveGroup(landscape: Boolean, g: ControlGroup, dxDp: Float, dyDp: Float) {
        val c = _state.value
        val (x, y) = c.offset(landscape, g)
        _state.value = c.copy(offsets = c.offsets + (Controls.key(landscape, g) to ((x + dxDp) to (y + dyDp))))
    }

    /** Writes the current in-memory state to disk (end of a drag / leaving the layout editor). */
    fun persist() = save(_state.value)

    fun resetLayout(landscape: Boolean) = update { c ->
        c.copy(offsets = c.offsets.filterKeys { !it.startsWith(if (landscape) "l:" else "p:") })
    }

    private fun load() = Controls(
        opacity = prefs.getFloat("opacity", 0.6f),
        scale = prefs.getFloat("scale", 1f),
        haptics = prefs.getBoolean("haptics", true),
        rumbleOnPhone = prefs.getBoolean("rumble_phone", true),
        hideWithController = prefs.getBoolean("hide_with_controller", true),
        rewind = prefs.getBoolean("rewind", false),
        smooth = prefs.getBoolean("smooth", true),
        gameDefaults = prefs.getString("game_defaults", "") ?: "",
        dpadAsStick = prefs.getBoolean("dpad_as_stick", false),
        stickAsDpad = prefs.getBoolean("stick_as_dpad", false),
        deadZone = prefs.getFloat("dead_zone", 0.15f).coerceIn(0.05f, 0.4f),
        arcadeTouch = prefs.getBoolean("arcade_touch", false),
        aspect = prefs.getString("aspect", "ORIGINAL") ?: "ORIGINAL",
        ffSpeed = prefs.getInt("ff_speed", 3).coerceIn(2, 4),
        showFps = prefs.getBoolean("show_fps", false),
        quickButtons = prefs.getBoolean("quick_buttons", false),
        autoResume = AutoResume.entries.firstOrNull { it.name == prefs.getString("auto_resume", null) } ?: AutoResume.ASK,
        nintendoLayout = prefs.getBoolean("nintendo_layout", false),
        keyMap = prefs.getStringSet("key_map", emptySet()).orEmpty().mapNotNull { e ->
            val k = e.substringBefore('=').toIntOrNull()
            val v = e.substringAfter('=').toIntOrNull()
            if (k != null && v != null) k to v else null
        }.toMap(),
        extraButton = ExtraButton.of(prefs.getString("extra_button", null)),
        profiles = prefs.getStringSet("pad_profiles", emptySet()).orEmpty().mapNotNull(PadProfile::decode).toMap(),
        offsets = prefs.getStringSet("offsets", emptySet()).orEmpty().mapNotNull { e ->
            // "p:DPAD=12.0,-30.5"
            val k = e.substringBefore('=')
            val v = e.substringAfter('=').split(',').mapNotNull { it.toFloatOrNull() }
            if (v.size == 2) k to (v[0] to v[1]) else null
        }.toMap(),
    )

    private fun save(c: Controls) = prefs.edit()
        .putFloat("opacity", c.opacity)
        .putFloat("scale", c.scale)
        .putBoolean("haptics", c.haptics)
        .putBoolean("rumble_phone", c.rumbleOnPhone)
        .putBoolean("hide_with_controller", c.hideWithController)
        .putBoolean("rewind", c.rewind)
        .putBoolean("smooth", c.smooth)
        .putString("game_defaults", c.gameDefaults)
        .putBoolean("dpad_as_stick", c.dpadAsStick)
        .putBoolean("stick_as_dpad", c.stickAsDpad)
        .putFloat("dead_zone", c.deadZone)
        .putBoolean("arcade_touch", c.arcadeTouch)
        .putString("aspect", c.aspect)
        .putInt("ff_speed", c.ffSpeed)
        .putBoolean("show_fps", c.showFps)
        .putBoolean("quick_buttons", c.quickButtons)
        .putString("auto_resume", c.autoResume.name)
        .putBoolean("nintendo_layout", c.nintendoLayout)
        .putStringSet("key_map", c.keyMap.map { (k, v) -> "$k=$v" }.toSet())
        .putString("extra_button", c.extraButton.name)
        .putStringSet("pad_profiles", c.profiles.map { (d, p) -> p.encode(d) }.toSet())
        .putStringSet("offsets", c.offsets.map { (k, v) -> "$k=${v.first},${v.second}" }.toSet())
        .apply()
}
