package com.quillandcell.den128.domain

/**
 * GameShark / CodeBreaker codes (pure, unit-tested).
 *
 * A code is one or more groups of 8 hex digits: type + address, then the value(s):
 *   02123456 0000270F
 *   0D123456 00000004  00123458 00000063     (a condition, then what it switches on)
 * People paste them with spaces, dashes, line breaks or "+" between groups. We keep the groups
 * and join them with '+'. The core understands encrypted codes too.
 */
object CheatCode {
    const val MAX_LINES = 256

    sealed interface Parsed {
        data class Ok(val code: String, val lines: Int) : Parsed
        data class Bad(val reason: String) : Parsed
    }

    fun parse(text: String): Parsed {
        val tokens = Regex("[0-9A-Fa-f]+").findAll(text).map { it.value.uppercase() }.toList()
        if (tokens.isEmpty()) return Parsed.Bad("Type a code like 02123456 0000270F.")
        val hex = ArrayList<String>()
        for (t in tokens) when {
            t.length % 8 == 0 -> hex += t.chunked(8)
            t.length < 8 && hex.isNotEmpty() -> hex += t.padStart(8, '0')     // "...  63" typed without the zeros
            else -> return Parsed.Bad("\"$t\" isn't part of a code (each part is 8 letters or digits).")
        }
        if (hex.size < 2) return Parsed.Bad("The value is missing (a code is 8 digits, a space, then 8 digits).")
        if (hex.size > MAX_LINES * 2) return Parsed.Bad("That code is too long.")
        return Parsed.Ok(hex.joinToString("+"), (hex.size + 1) / 2)
    }

    /** Two groups per line for display / editing. */
    fun pretty(code: String) = code.split('+').chunked(2).joinToString("\n") { it.joinToString(" ") }

    data class ChtEntry(val description: String, val code: String, val enabled: Boolean)

    /**
     * RetroArch .cht (the format the libretro-database and most code sites use):
     *   cheats = 2
     *   cheat0_desc = "Infinite HP"
     *   cheat0_code = "02123456+0000270F"
     *   cheat0_enable = false
     * Unparseable codes are counted, not fatal.
     */
    fun parseCht(text: String): Pair<List<ChtEntry>, Int> {
        val kv = HashMap<String, String>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            kv[line.substring(0, eq).trim().lowercase()] = line.substring(eq + 1).trim().removeSurrounding("\"")
        }
        val n = kv["cheats"]?.toIntOrNull()
            ?: (kv.keys.mapNotNull { Regex("""cheat(\d+)_code""").matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull()?.plus(1) ?: 0)
        val out = ArrayList<ChtEntry>()
        var bad = 0
        for (i in 0 until n.coerceAtMost(10_000)) {
            val codeText = kv["cheat${i}_code"] ?: continue
            when (val p = parse(codeText)) {
                is Parsed.Ok -> out += ChtEntry(
                    description = (kv["cheat${i}_desc"] ?: "").ifBlank { "Cheat ${i + 1}" }.take(120),
                    code = p.code,
                    enabled = kv["cheat${i}_enable"].equals("true", ignoreCase = true),
                )
                is Parsed.Bad -> bad++
            }
        }
        return out to bad
    }

    fun toCht(entries: List<ChtEntry>): String = buildString {
        append("cheats = ${entries.size}\n\n")
        entries.forEachIndexed { i, e ->
            append("cheat${i}_desc = \"${e.description.replace("\"", "'")}\"\n")
            append("cheat${i}_code = \"${e.code}\"\n")
            append("cheat${i}_enable = ${e.enabled}\n\n")
        }
    }
}
