package com.quillandcell.den128.domain

/**
 * Matches memory card files from another emulator (or a 128-Bit Den export) to games in the
 * library, by name (pure, unit-tested). Handles:
 *  - Flycast / RetroArch per-game cards: "Legend of X (USA).A1.bin"
 *  - 128-Bit Den's own export: "Legend of X_ Part 2.bin"  (title with unsafe characters as "_")
 *  - product codes: "T-1234M.A1.bin" (when the game's code is known)
 * Only the first card (A1) is matched; cards in other ports or slots are reported, not imported.
 */
object MemoryCardMatcher {
    val CARD_EXT = setOf("bin", "vmu", "dcm")

    data class Game(val groupKey: String, val names: List<String>, val serial: String? = null)

    data class Result(
        /** card file name -> game groupKey (at most one card per game). */
        val matches: Map<String, String>,
        val unmatched: List<String>,
        val slot2: List<String>,
    )

    fun isCard(name: String) = name.substringAfterLast('.', "").lowercase() in CARD_EXT

    private val SERIAL = Regex("""\b(T|MK|HDR|610)[-_ ]?(\d{3,5})([A-Z]?)(?:[-_ ]?(\d{2}))?\b""", RegexOption.IGNORE_CASE)
    private val SLOT = Regex("""[._]([A-D][12])$""")   // ".A1", ".B2": controller port and slot
    private val TAGS = Regex("""\s*[(\[][^)\]]*[)\]]""")

    /** "T-1234M", "t_1234m" -> "T1234M" */
    fun serialIn(text: String): String? =
        SERIAL.find(text)?.let { (it.groupValues[1] + it.groupValues[2] + it.groupValues[3]).uppercase() }

    /** Card / game name -> comparable key: no extension, disc tag, punctuation or case. */
    fun nameKey(name: String): String =
        CoverMatcher.key(name).replace(Regex("""[^\p{L}\p{N}()\[\]]+"""), " ").replace(Regex("""\s+"""), " ").trim()

    /** Same, with region / version tags dropped: "legend (usa) (rev 1)" -> "legend". */
    fun looseKey(name: String): String = nameKey(name).replace(TAGS, "").replace(Regex("""\s+"""), " ").trim()

    fun match(cards: List<String>, games: List<Game>): Result {
        val bySerial = HashMap<String, String>()
        val byName = HashMap<String, String>()
        val byLoose = HashMap<String, MutableSet<String>>()
        for (g in games) {
            g.serial?.let(::serialIn)?.let { bySerial.putIfAbsent(it, g.groupKey) }
            for (n in g.names) {
                val k = nameKey(n)
                if (k.isNotEmpty()) byName.putIfAbsent(k, g.groupKey)
                val lk = looseKey(n)
                if (lk.isNotEmpty()) byLoose.getOrPut(lk) { LinkedHashSet() } += g.groupKey
            }
        }
        val matches = LinkedHashMap<String, String>()
        val taken = HashSet<String>()
        val unmatched = ArrayList<String>()
        val slot2 = ArrayList<String>()
        // Exact names first, so "Legend (USA).A1.bin" beats a looser "Legend.vmu" for the same game.
        val ranked = cards.filter(::isCard).map { card ->
            val base = card.substringAfterLast('/').substringBeforeLast('.')
            val slot = SLOT.find(base)?.groupValues?.get(1)
            val stem = if (slot != null) base.removeRange(SLOT.find(base)!!.range) else base
            Triple(card, stem, slot)
        }
        val pending = ArrayList<Pair<String, String>>()
        for ((card, stem, slot) in ranked) {
            if (slot != null && slot != "A1") { slot2 += card; continue }
            pending += card to stem
        }
        fun resolve(stem: String, loose: Boolean): String? {
            serialIn(stem)?.let { s -> bySerial[s]?.let { return it } }
            if (!loose) return byName[nameKey(stem)]
            return byLoose[looseKey(stem)]?.singleOrNull()      // ambiguous loose names never guess
        }
        for (pass in listOf(false, true)) {
            val next = ArrayList<Pair<String, String>>()
            for ((card, stem) in pending) {
                val key = resolve(stem, pass)
                if (key != null && taken.add(key)) matches[card] = key else next += card to stem
            }
            pending.clear(); pending += next
        }
        unmatched += pending.map { it.first }
        return Result(matches, unmatched, slot2)
    }
}
