package com.quillandcell.den128.domain

/**
 * What to take out of a zipped game, and what to boot afterwards (pure, unit-tested).
 * Only disc-image files are extracted; readme files, covers, executables and anything with
 * a path that tries to leave the extraction folder are ignored.
 */
object ZipContents {
    /** Disc image parts worth extracting. */
    val EXTRACT_EXT = setOf("gdi", "cdi", "cue", "bin", "raw", "iso", "chd", "m3u", "elf")

    /**
     * A safe relative path for an entry, or null to skip it. Keeps sub-folders (cue sheets refer
     * to their tracks relatively) but never "..", absolute paths or drive letters.
     */
    fun safeName(entryName: String): String? {
        val n = entryName.replace('\\', '/').trimStart('/')
        if (n.isEmpty() || n.endsWith("/") || n.any { it < ' ' }) return null
        val parts = n.split('/')
        if (parts.any { it == ".." || it == "." || it.isEmpty() || ':' in it }) return null
        if (parts.any { it.startsWith("__MACOSX", ignoreCase = true) || it.startsWith("._") }) return null
        val ext = n.substringAfterLast('.', "").lowercase()
        return if (ext in EXTRACT_EXT) n else null
    }

    /** True if an archive's file list holds a disc or a homebrew program; other archives never reach the library. */
    fun hasDisc(entryNames: List<String>) = entryNames.any { it.substringAfterLast('.', "").lowercase() in setOf("gdi", "cdi", "cue", "chd", "elf") }

    /**
     * Which extracted files to boot, in disc order: the zip's own .m3u if it has one, else every
     * .gdi, .chd, .cdi or .cue (multi-disc zips), else a homebrew .elf.
     * [paths] are the extracted relative paths. Empty = no disc in this zip.
     */
    fun pickPlayable(paths: List<String>): List<String> {
        fun ext(p: String) = p.substringAfterLast('.', "").lowercase()
        fun ordered(list: List<String>) = list.sortedWith(compareBy(
            { DiscGrouping.parseDiscNumber(it.substringAfterLast('/').substringBeforeLast('.')).second ?: 0 },
            { it.lowercase() }))
        paths.filter { ext(it) == "m3u" }.let { if (it.isNotEmpty()) return listOf(it.minBy { p -> p.length }) }
        for (group in listOf("gdi", "chd", "cdi", "cue", "elf")) {
            val hits = paths.filter { ext(it) == group }
            if (hits.isNotEmpty()) return ordered(hits)
        }
        return emptyList()
    }
}
