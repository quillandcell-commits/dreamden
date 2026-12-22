package com.quillandcell.den128.domain

/**
 * The names of the covers in the libretro-thumbnails collection, with each game's disc codes and
 * checksums (assets/cover_names.tsv). Matching happens here, on the device: only a cover that is
 * known to exist is ever asked for. Pure, unit-tested.
 */
class CoverNames(lines: Sequence<String>) {
    private class Item(val name: String) { val tags = tagsOf(name) }

    private val byName = HashMap<String, Item>()
    private val byTitle = HashMap<String, MutableList<Item>>()
    private val byCode = HashMap<String, MutableList<Item>>()
    private val bySum = HashMap<String, Item>()
    private val sizes = HashSet<Long>()
    val size get() = byName.size

    init {
        for (line in lines) {
            val p = line.split('\t')
            if (p[0].isBlank()) continue
            val item = Item(p[0])
            byName[p[0].lowercase()] = item
            byTitle.getOrPut(titleKey(p[0])) { ArrayList() } += item
            p.getOrNull(1)?.split(',')?.filter { it.isNotEmpty() }?.forEach { byCode.getOrPut(it) { ArrayList() } += item }
            p.getOrNull(2)?.split(',')?.filter { it.isNotEmpty() }?.forEach { bySum.putIfAbsent(it, item); sizes += it.substringBefore(':').toLong() }
        }
    }

    /** By the product code in the disc's own header. [hints] (file names) settle regions and revisions. */
    fun byDiscCode(code: String, hints: List<String>): String? =
        byCode[codeKey(code)]?.let { best(it, hints) }?.name

    /** Worth computing a checksum for a track of this size? */
    fun knowsSize(bytes: Long) = bytes in sizes
    fun byChecksum(size: Long, crc32: Long): String? = bySum["%d:%08x".format(size, crc32)]?.name

    /** By file name or title: exactly as named first, then without tags and punctuation. */
    fun byFileName(names: List<String>): String? {
        val clean = names.map { DiscGrouping.parseDiscNumber(stem(it)).first }
        for (n in names.map(::stem) + clean) byName[forbidden.replace(n, "_").lowercase()]?.let { return it.name }
        for (n in clean) {
            val k = titleKey(n)
            if (k.isNotEmpty()) byTitle[k]?.let { return best(it, names)?.name }
        }
        return null
    }

    private fun best(items: List<Item>, hints: List<String>): Item? {
        val want = hints.flatMap { tagsOf(it) }.toSet()
        return items.sortedWith(compareBy(
            { -it.tags.count { t -> t in want } },
            { i -> REGIONS.indexOfFirst { it in i.tags }.let { if (it < 0) REGIONS.size else it } },
            { DiscGrouping.parseDiscNumber(it.name).second ?: 0 },
            { it.name.length }, { it.name })).firstOrNull()
    }

    companion object {
        private val REGIONS = listOf("usa", "world", "europe", "uk", "japan")
        private val forbidden = Regex("""[&*/:`<>?\\|"]""")
        private val groups = Regex("""\(([^)]*)\)|\[([^\]]*)]""")

        private fun stem(name: String): String {
            val n = name.substringAfterLast('/')
            return if (GameFormat.of(n) != null) n.substringBeforeLast('.') else n
        }

        /** "Legend of X, The (USA) (Rev A)" and "The_Legend_of_X" both become "legend of x". */
        fun titleKey(name: String): String {
            var n = groups.replace(name, " ").lowercase().replace("&", " and ").replace(" _ ", " and ").replace('_', ' ')
            n = n.replace(Regex("""['’.]"""), "")
            n = n.replace(Regex(""",\s*(the|a|an)\b"""), " ")
            n = n.replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
            return n.removePrefix("the ").removePrefix("a ").removePrefix("an ")
        }

        /** "MK-51064-50", "MK-5106450" and "5106450" are the same disc. */
        fun codeKey(code: String) = code.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.removePrefix("MK")

        private fun tagsOf(name: String): Set<String> = groups.findAll(name)
            .flatMap { (it.groupValues[1] + "," + it.groupValues[2]).split(',') }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            .map { when (it) { "us", "u" -> "usa"; "eu", "e", "pal" -> "europe"; "jp", "j", "jpn" -> "japan"; else -> it } }.toSet()
    }
}

/**
 * Where a cover came from, kept in its file name. A lower number wins. The order is: the player's
 * own pick, the picture on the disc, an image beside the game, a downloaded cover, then the last
 * frame played. With [boxArtFirst] the disc's (small) picture moves behind the downloaded cover.
 */
object CoverRank {
    const val DISC = "disc_"; const val FOUND = "found_"; const val NET = "net_"; const val AUTO = "auto_"
    const val PICKED = 0; const val NONE = 9

    fun of(fileName: String?, boxArtFirst: Boolean): Int = when {
        fileName == null -> NONE
        fileName.startsWith(DISC) -> if (boxArtFirst) 4 else 1
        fileName.startsWith(FOUND) -> 2
        fileName.startsWith(NET) -> 3
        fileName.startsWith(AUTO) -> 5
        else -> PICKED
    }
}
