package com.quillandcell.den128.domain

/** Extracts the track files a .gdi points at. Lines look like: 3 45000 4 2352 "track 03.bin" 0 */
object GdiParser {
    private val line = Regex("""^\s*\d+\s+\d+\s+\d+\s+\d+\s+(?:"([^"]+)"|(\S+))\s+-?\d+\s*$""")

    fun referencedFiles(text: String): List<String> = text.removePrefix("\uFEFF").lineSequence()
        .mapNotNull { l -> line.matchEntire(l)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } } }
        .map { it.replace('\\', '/').substringAfterLast('/') }
        .distinct().toList()
}
