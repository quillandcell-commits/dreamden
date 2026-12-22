package com.quillandcell.den128.core

/**
 * Every emulator setting the player can change, described once. The in-game menu shows them for
 * the running game, Settings shows the same list as defaults for all games, and [coreOptions]
 * turns the player's picks into the core's own option names. Values are stored as
 * "key=choice" pairs, so adding a setting never needs a database change.
 */
object GameOptions {
    data class Choice(val label: String, val core: Map<String, String>)
    enum class Section(val title: String) { PICTURE("Picture"), SPEED("Performance"), GAME("Console"), CARD("Memory card screen") }
    data class Option(
        val key: String, val section: Section, val title: String, val help: String,
        val choices: List<Choice>, val default: Int,
        /** True when the core only reads it while starting a game. */
        val needsRestart: Boolean = false,
    )

    private const val P = "reicast_"
    private fun one(name: String, vararg labelToValue: Pair<String, String>) =
        labelToValue.map { (l, v) -> Choice(l, mapOf(P + name to v)) }
    private fun onOff(name: String) = one(name, "Off" to "disabled", "On" to "enabled")

    val ALL: List<Option> = listOf(
        Option("res", Section.PICTURE, "Resolution",
            "Higher is sharper. If a game slows down, try this first.",
            one("internal_resolution", "Original" to "640x480", "2×" to "1280x960", "3×" to "1920x1440", "4×" to "2560x1920"), 1),
        Option("wide", Section.PICTURE, "Widescreen",
            "\"Patch\" uses a built-in fix made for the game, when there is one. \"Wide 3D\" works in most 3D games but can show gaps at the edges.",
            listOf(
                Choice("Off", mapOf(P + "widescreen_cheats" to "disabled", P + "widescreen_hack" to "disabled")),
                Choice("Patch", mapOf(P + "widescreen_cheats" to "enabled", P + "widescreen_hack" to "disabled")),
                Choice("Wide 3D", mapOf(P + "widescreen_cheats" to "disabled", P + "widescreen_hack" to "enabled")),
            ), 0),
        Option("filter", Section.PICTURE, "Texture filter", "\"Game\" is what the game asked for.",
            one("texture_filtering", "Game" to "0", "Pixelated" to "1", "Smooth" to "2"), 0),
        Option("aniso", Section.PICTURE, "Distant floors and walls (anisotropic)", "Keeps surfaces seen at an angle sharp.",
            one("anisotropic_filtering", "Off" to "off", "2×" to "2", "4×" to "4", "8×" to "8", "16×" to "16"), 2),
        Option("texup", Section.PICTURE, "Texture upscaling", "Redraws low-resolution textures smoother. Heavy: for fast phones.",
            one("texupscale", "Off" to "1", "2×" to "2", "4×" to "4", "6×" to "6"), 0),
        Option("sort", Section.PICTURE, "Transparency", "\"Exact\" fixes glass, smoke and shadows drawn in the wrong order. It needs a fast phone.",
            one("alpha_sorting", "Fast" to "per-strip (fast, least accurate)", "Normal" to "per-triangle (normal)", "Exact" to "per-pixel (accurate)"), 1, needsRestart = true),
        Option("hdtex", Section.PICTURE, "Your HD texture packs", "Uses a texture pack you added for this game.",
            onOff("custom_textures"), 0, needsRestart = true),

        Option("skip", Section.SPEED, "Automatic frame skip", "Drops a few pictures to keep game speed and sound steady when the phone can't keep up.",
            one("auto_skip_frame", "Off" to "disabled", "Some" to "some", "More" to "more"), 1),
        Option("skipn", Section.SPEED, "Fixed frame skip", "Always leaves out this many pictures. For slow phones.",
            one("frame_skipping", "Off" to "disabled", "1" to "1", "2" to "2", "3" to "3"), 0),
        Option("cpu", Section.SPEED, "Console speed boost", "Smooths out games that slowed down on the real console. Set it back to Off if a game misbehaves.",
            one("sh4clock", "Off" to "200", "Boost" to "240", "Max" to "300"), 0),
        Option("cd", Section.SPEED, "Fast disc loading", "Shorter loading screens. A few games need the real speed.",
            onOff("gdrom_fast_loading"), 1),
        Option("shadow", Section.SPEED, "Shadows", "Turning shadow volumes off is faster on slow phones.",
            onOff("volume_modifier_enable"), 1),
        Option("dsp", Section.SPEED, "Sound effects processor", "Echo and reverb, as on the console. Costs some speed.",
            onOff("enable_dsp"), 0),
        Option("rtt", Section.SPEED, "Copy effects to video memory", "Fixes missing screens or effects in a few games. Slower.",
            onOff("enable_rttb"), 0),
        Option("fbemu", Section.SPEED, "Full picture emulation", "For the few games that draw straight to the screen and stay black. Slow.",
            onOff("emulate_framebuffer"), 0),

        Option("region", Section.GAME, "Console region", "Automatic follows the game.",
            one("region", "Auto" to "Default", "USA" to "USA", "Europe" to "Europe", "Japan" to "Japan"), 0, needsRestart = true),
        Option("lang", Section.GAME, "Console language", "For games that offer several languages.",
            one("language", "Auto" to "Default", "English" to "English", "Español" to "Spanish", "Français" to "French",
                "Deutsch" to "German", "Italiano" to "Italian", "日本語" to "Japanese"), 0, needsRestart = true),
        Option("cable", Section.GAME, "Video cable", "VGA is sharpest. A few games only start with a TV cable.",
            one("cable_type", "VGA" to "VGA", "TV (RGB)" to "TV (RGB)", "TV" to "TV (Composite)"), 0, needsRestart = true),
        Option("hz", Section.GAME, "TV standard", "50 Hz is for European games that need it.",
            one("broadcast", "Auto" to "Default", "60 Hz" to "NTSC", "50 Hz" to "PAL"), 0, needsRestart = true),

        Option("vmu", Section.CARD, "Show the memory card's little screen", "Some games draw a face, a radar or your health on it.",
            one("vmu1_screen_display", "Off" to "disabled", "On" to "enabled"), 0),
        Option("vmupos", Section.CARD, "Where", "",
            one("vmu1_screen_position", "Top left" to "Upper Left", "Top right" to "Upper Right", "Bottom left" to "Lower Left", "Bottom right" to "Lower Right"), 0),
        Option("vmusize", Section.CARD, "Size", "",
            one("vmu1_screen_size_mult", "Small" to "1x", "Medium" to "2x", "Large" to "3x", "Huge" to "4x"), 1),
        Option("vmubeep", Section.CARD, "Card beeps", "Plays the memory card's own sounds.", onOff("vmu_sound"), 0),
    )
    private val byKey = ALL.associateBy { it.key }

    /** Fixed core settings that aren't choices. */
    private val FIXED = mapOf(
        P + "threaded_rendering" to "enabled",
        P + "delay_frame_swapping" to "enabled",
        P + "hle_bios" to "disabled",           // = use the player's own BIOS if imported, else the built-in one
        P + "per_content_vmus" to "All VMUs",
        P + "show_vmu_screen_settings" to "enabled",
        P + "analog_stick_deadzone" to "0%",     // GamepadInput applies its own
        P + "trigger_deadzone" to "0%",
        P + "digital_triggers" to "disabled",
        P + "device_port1_slot1" to "VMU",
        P + "device_port1_slot2" to "Purupuru",
        P + "force_freeplay" to "disabled",
        P + "allow_service_buttons" to "disabled",
        P + "emulate_bba" to "disabled",         // nothing in this app goes online
        P + "upnp" to "disabled",
        P + "dcnet" to "disabled",
        P + "lightgun1_crosshair" to "White",
        P + "lightgun2_crosshair" to "Red",
        P + "texupscale_max_filtered_texture_size" to "256",
    )

    fun option(key: String): Option? = byKey[key]

    fun parse(text: String?): Map<String, Int> = text.orEmpty().split(';').mapNotNull { e ->
        val k = e.substringBefore('=')
        val o = byKey[k] ?: return@mapNotNull null
        val v = e.substringAfter('=', "").toIntOrNull() ?: return@mapNotNull null
        if (v in o.choices.indices) k to v else null
    }.toMap()

    fun encode(picks: Map<String, Int>): String = picks.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${it.value}" }

    /** The pick in effect: this game's, else the player's default, else ours. */
    fun effective(o: Option, game: Map<String, Int>, defaults: Map<String, Int>): Int = game[o.key] ?: defaults[o.key] ?: o.default

    fun coreOptions(game: Map<String, Int>, defaults: Map<String, Int>): Map<String, String> {
        val out = LinkedHashMap(FIXED)
        for (o in ALL) out.putAll(o.choices[effective(o, game, defaults)].core)
        return out
    }
}
