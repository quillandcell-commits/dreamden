package com.quillandcell.den128.domain

/**
 * Turns a flat list of files from the user's folder into library entries:
 * multi-disc sets ("Disc 1", "CD2", "(Disc 3 of 4)"...) collapse into ONE tile.
 */
data class DiscFile(
    val fileName: String,
    val relativePath: String,       // path inside the library folder, '/'-separated, e.g. "RPG/Saga (Disc 1).chd"
    val sizeBytes: Long = 0,
    val lastModified: Long = 0,
    val documentUri: String = "",   // SAF document URI (informational; launching uses relativePath)
)

data class LibraryGame(
    val title: String,          // cleaned display title, e.g. "Star Saga (USA)"
    val groupKey: String,       // stable id for the group (lower-cased base name)
    val discs: List<DiscFile>,  // ordered disc 1..n (or the single playable file)
    val playlist: DiscFile?,    // the .m3u if the user already has one
) {
    val discCount get() = discs.size
}

object DiscGrouping {
    // "(Disc 1)", "(Disc 1 of 3)", "[Disk 2]", "- CD3", "_cd 1", "Disc1".
    // The keyword must start a word (not "ABCD2") and the number must end one (not "CD2X").
    private val discTag = Regex(
        """[\s_\-]*[\(\[]?\s*(?<![A-Za-z0-9])(?:disc|disk|cd)\s*[_\- ]?(\d{1,2})(?![A-Za-z0-9])(?:\s*of\s*\d{1,2})?\s*[\)\]]?""",
        RegexOption.IGNORE_CASE
    )

    /** Returns (baseTitle, discNumber or null). */
    fun parseDiscNumber(nameWithoutExt: String): Pair<String, Int?> {
        val m = discTag.findAll(nameWithoutExt).lastOrNull() ?: return nameWithoutExt.trim() to null
        val base = (nameWithoutExt.removeRange(m.range)).replace(Regex("""\s{2,}"""), " ").trim()
        return base to m.groupValues[1].toInt()
    }

    /** File names that say nothing ("disc.gdi" in a folder per game): the folder names the game. */
    private val GENERIC = Regex("""(disc|disk|game|image|track|gd|dc|cd|dump|rip)?[\s_\-]*\d{0,2}""", RegexOption.IGNORE_CASE)

    /** The name a file goes by in the library, without extension. */
    fun baseName(f: DiscFile): String {
        val stem = f.fileName.substringBeforeLast('.')
        val folder = f.relativePath.substringBeforeLast('/', "").substringAfterLast('/')
        return if (folder.isNotEmpty() && GENERIC.matches(stem)) folder else stem
    }

    fun group(
        files: List<DiscFile>, readText: (DiscFile) -> String? = { null },
    ): List<LibraryGame> {
        fun dir(f: DiscFile) = f.relativePath.substringBeforeLast('/', "").lowercase()
        val byName = files.associateBy { it.fileName.lowercase() }
        val byPath = files.associateBy { it.relativePath.lowercase() }
        val hidden = mutableSetOf<String>()   // "folder/file" (lower case) consumed by a playlist
        val result = mutableListOf<LibraryGame>()

        // 1) existing .m3u playlists win: their discs become one tile
        files.filter { GameFormat.of(it.fileName) == GameFormat.M3U }.forEach { m3u ->
            val entries = readText(m3u)?.let { M3uParser.parse(it) }.orEmpty()
            // Look beside the playlist first: every .gdi may be called "disc.gdi" in its own folder.
            val discs = entries.mapNotNull {
                val rel = it.removePrefix("./").lowercase()
                byPath[if (dir(m3u).isEmpty()) rel else dir(m3u) + "/" + rel] ?: byName[rel.substringAfterLast('/')]
            }
            if (discs.isNotEmpty()) {
                discs.forEach { hidden += dir(it) + "/" + it.fileName.lowercase() }
                val name = m3u.fileName.substringBeforeLast('.')
                result += LibraryGame(prettyTitle(name), name.lowercase(), discs, playlist = m3u)
            }
        }
        // 2) everything else playable: group by base title
        val playable = files.filter { f ->
            val fmt = GameFormat.of(f.fileName) ?: return@filter false
            (dir(f) + "/" + f.fileName.lowercase()) !in hidden && !fmt.isPlaylist && !fmt.isCompanion &&
                !isDuplicateSheet(f, files, ::dir)
        }
        playable.groupBy { parseDiscNumber(baseName(it)).first.lowercase() }
            .forEach { (key, group) ->
                val sorted = group.sortedWith(compareBy(
                    { parseDiscNumber(baseName(it)).second ?: 0 },
                    { formatRank(it.fileName) }))
                // If the same disc exists in two formats (e.g. .chd and .cue), keep the best one.
                val discs = sorted.distinctBy { parseDiscNumber(baseName(it)).second ?: 0 }
                val title = prettyTitle(parseDiscNumber(baseName(discs.first())).first)
                result += LibraryGame(title, key, discs, playlist = null)
            }
        return result.sortedBy { it.title.lowercase() }
    }

    /**
     * "007_-_tomorrow_never_dies" -> "007 - Tomorrow Never Dies". Only touches underscore-for-space
     * names (common in zip archives); normal names are shown exactly as the player named them.
     */
    fun prettyTitle(name: String): String {
        if (' ' in name || '_' !in name) return name
        val spaced = name.replace('_', ' ').replace(Regex("""\s{2,}"""), " ").trim()
        if (spaced != spaced.lowercase()) return spaced
        return spaced.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
    }

    /** A .cue next to a .gdi in the same folder describes the same disc: keep the .gdi. */
    private fun isDuplicateSheet(f: DiscFile, all: List<DiscFile>, dir: (DiscFile) -> String): Boolean =
        GameFormat.of(f.fileName) == GameFormat.CUE &&
            all.any { GameFormat.of(it.fileName) == GameFormat.GDI && dir(it) == dir(f) && dir(f).isNotEmpty() }

    /** Lower is better when the same disc is present in several formats. */
    private fun formatRank(fileName: String) = when (GameFormat.of(fileName)) {
        GameFormat.CHD -> 0; GameFormat.GDI -> 1; GameFormat.CDI -> 2; GameFormat.CUE -> 3
        GameFormat.ELF -> 5; GameFormat.ZIP, GameFormat.SEVEN_ZIP -> 8; else -> 9
    }
}
